package local.bhashai;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.function.BooleanSupplier;
import com.google.gson.stream.JsonReader;

/** NLLB sentence translation. Same implementation on Android and the JVM test harness. */
public final class Translator implements AutoCloseable {
    private final HashMap<String,Integer> vocab=new HashMap<>(350000);
    private final String[] words=new String[256206];
    private final long[] pairs=new long[1<<20];
    private final int[] ranks=new int[1<<20];
    private final OrtEnvironment env;
    private final OrtSession encoder,decoder;
    private int slot(long key){
        int i=(int)((key*0x9e3779b97f4a7c15L)>>>44);
        while(pairs[i]!=0 && pairs[i]!=key)i=(i+1)&(pairs.length-1);
        return i;
    }
    private long pair(int left,int right){return (((long)left+1)<<20)+right;}
    private void load(File dir)throws IOException{
        try(JsonReader json=new JsonReader(new BufferedReader(new InputStreamReader(new FileInputStream(new File(dir,"tokenizer.json")),StandardCharsets.UTF_8)))){
            json.beginObject();
            while(json.hasNext()){
                if(!json.nextName().equals("model")){json.skipValue();continue;}
                json.beginObject();
                while(json.hasNext()){
                    String field=json.nextName();
                    if(field.equals("vocab")){
                        json.beginObject();
                        while(json.hasNext()){
                            String word=json.nextName();int id=json.nextInt();
                            words[id]=word;vocab.put(word,id);
                        }
                        json.endObject();
                    }else if(field.equals("merges")){
                        int n=0;json.beginArray();
                        while(json.hasNext()){
                            String rule=json.nextString();
                            int split=rule.indexOf(' ');
                            Integer a=vocab.get(rule.substring(0,split)),b=vocab.get(rule.substring(split+1));
                            if(a!=null&&b!=null){
                                long key=pair(a,b);int index=slot(key);
                                pairs[index]=key;ranks[index]=++n;
                            }
                        }
                        json.endArray();
                    }else json.skipValue();
                }
                json.endObject();
            }
            json.endObject();
        }
    }
    public Translator(File dir)throws Exception{
        load(dir);
        env=OrtEnvironment.getEnvironment();
        env.setTelemetry(false);
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            options.setIntraOpNumThreads(2);options.setInterOpNumThreads(1);
            options.setMemoryPatternOptimization(false);options.setCPUArenaAllocator(false);
            encoder=env.createSession(new File(dir,"encoder_model_quantized.onnx").getPath(),options);
            try{decoder=env.createSession(new File(dir,"decoder_model_quantized.onnx").getPath(),options);}
            catch(Exception e){encoder.close();throw e;}
        }
    }
    private long[] encode(String text,String source){
        ArrayList<Integer> seq=new ArrayList<>();seq.add(vocab.get(source));
        String normalized=Normalizer.normalize(text,Normalizer.Form.NFKC);
        for(String w:normalized.trim().split("\\s+")){
            List<Integer> part=new ArrayList<>();
            ("▁"+w).codePoints().forEach(c->part.add(vocab.getOrDefault(new String(Character.toChars(c)),3)));
            while(part.size()>1){
                int best=Integer.MAX_VALUE,at=-1;
                for(int i=0;i<part.size()-1;i++){
                    int r=ranks[slot(pair(part.get(i),part.get(i+1)))];
                    if(r!=0 && r<best){best=r;at=i;}
                }
                if(at<0)break;
                int merged=vocab.get(words[part.get(at)]+words[part.get(at+1)]);
                part.set(at,merged);part.remove(at+1);
            }
            seq.addAll(part);
        }
        seq.add(2);
        long[] ids=new long[seq.size()];for(int i=0;i<ids.length;i++)ids[i]=seq.get(i);
        return ids;
    }
    private OnnxTensor tensor(long[] x)throws OrtException{
        return OnnxTensor.createTensor(env,LongBuffer.wrap(x),new long[]{1,x.length});
    }
    public String translate(String text,String source,String target,BooleanSupplier alive)throws Exception{
        if(!vocab.containsKey(source)||!vocab.containsKey(target))throw new IllegalArgumentException("Language unavailable in this pack.");
        long[] ids=encode(text,source), mask=new long[ids.length];Arrays.fill(mask,1L);
        Map<String,OnnxTensor> feed=new HashMap<>();
        try(OnnxTensor x=tensor(ids);OnnxTensor att=tensor(mask)){
            feed.put("input_ids",x);feed.put("attention_mask",att);
            try(OrtSession.Result enc=encoder.run(feed)){
                feed.clear();feed.put("encoder_attention_mask",att);
                feed.put("encoder_hidden_states",(OnnxTensor)enc.get(0));
                long[] out={2,vocab.get(target)};
                StringBuilder result=new StringBuilder();
                while(out.length<98){
                    if(!alive.getAsBoolean())throw new java.util.concurrent.CancellationException();
                    try(OnnxTensor step=tensor(out)){
                        feed.put("input_ids",step);
                        try(OrtSession.Result y=decoder.run(feed,Collections.singleton("logits"))){
                            FloatBuffer logits=((OnnxTensor)y.get(0)).getFloatBuffer();
                            int offset=logits.limit()-words.length;
                            int token=2;float best=Float.NEGATIVE_INFINITY;
                            for(int i=0;i<words.length;i++){
                                float score=logits.get(offset+i);
                                if(score>best){token=i;best=score;}
                            }
                            if(token==2){
                                String translated=result.toString().replace('▁',' ').trim();
                                if(translated.isEmpty())throw new IllegalStateException("No translation returned.");
                                return translated;
                            }
                            if(words[token]==null||token<4)throw new IllegalStateException("Unsupported symbol. Try a shorter sentence.");
                            out=Arrays.copyOf(out,out.length+1);out[out.length-1]=token;
                            result.append(words[token]);
                        }
                    }
                }
                throw new IllegalStateException("Output too long. Split the sentence and retry.");
            }
        }
    }
    public void close()throws OrtException{try{decoder.close();}finally{encoder.close();}}
}

package local.bhashai;

import com.google.ai.edge.litertlm.*;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public final class AI {
    private static volatile Conversation active;
    public static void stop() {
        Conversation c=active;
        if(c!=null)try { c.cancelProcess(); } catch(RuntimeException ignored){}
    }
    public static synchronized String run(String file,String cache,String prompt,Consumer<String> output) throws Exception {
        StringBuilder answer = new StringBuilder();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();
        try (Engine engine = new Engine(new EngineConfig(file,new Backend.CPU(),null,null,4096,null,cache))) {
            engine.initialize();
            try(Conversation session = engine.createConversation(new ConversationConfig())){
                active=session;
                try {
                    session.sendMessageAsync(prompt+"\n/no_think",new MessageCallback(){
                        public void onMessage(Message m){
                            for(Content c:m.getContents().getContents()) {
                                if(c instanceof Content.Text)answer.append(((Content.Text)c).getText());
                            }
                            output.accept(visible(answer.toString(),false));
                        }
                        public void onDone(){done.countDown();}
                        public void onError(Throwable t){error.set(t);done.countDown();}
                    }, Collections.<String,Object>singletonMap("enable_thinking",false));
                    if(!done.await(6,TimeUnit.MINUTES)){
                        session.cancelProcess();
                        throw new IllegalStateException("Time limit reached. Shorten the request.");
                    }
                    if(error.get()!=null)throw new IllegalStateException("Generation failed. Try a shorter question or smaller model.",error.get());
                } finally {active=null;}
            }
        }
        return visible(answer.toString(),true);
    }
    public static String visible(String value,boolean finished){
        String v=value.replaceAll("(?s)<think>.*?</think>","").replaceAll("(?s)<think>.*$","");
        if(!finished && v.lastIndexOf('<')>v.lastIndexOf('>'))v=v.substring(0,v.lastIndexOf('<'));
        return v.trim();
    }
}

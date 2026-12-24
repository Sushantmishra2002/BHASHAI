package local.bhashai;
import java.nio.*;
import java.util.*;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/** Bounded read-only CFB / Word 97-2003 main story reader. Never executes embedded content. */
public final class ClassicWord {
    private final byte[] raw;
    private final int size;
    private final int[] fat;
    private final Map<String,int[]> directory=new HashMap<>();
    private static void ok(boolean condition){if(!condition)throw new IllegalArgumentException("Unsupported, damaged or protected Word document. Save a DOCX copy.");}
    private static int u(byte[] b,int p){ok(p>=0&&p+1<b.length);return (b[p]&255)+((b[p+1]&255)<<8);}
    private static int v(byte[] b,int p){return u(b,p)|(u(b,p+2)<<16);}
    private static int[] ints(byte[] b){
        int[] r=new int[b.length/4];ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(r);return r;
    }
    private static byte[] chain(byte[] data,int sector,int[] links,int id,int len,int base){
        ok(len>=0&&len<=data.length);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        BitSet seen=new BitSet();
        while(id!=-2&&out.size()<len){
            ok(id>=0&&id<links.length&&id<(data.length-base)/sector&&!seen.get(id));
            seen.set(id);out.write(data,base+id*sector,Math.min(len-out.size(),sector));id=links[id];
        }
        return out.toByteArray();
    }
    private ClassicWord(byte[] data){
        raw=data; size=1<<u(data,30);
        ok((size==512||size==4096)&&u(data,32)==6&&data.length>=size);
        int n=v(data,44);ok(n>0&&n<=data.length/size&&n<=256);
        ByteArrayOutputStream sectors=new ByteArrayOutputStream();
        int p=76,remaining=109;
        for(int i=0;i<n;i++){
            if(remaining==0){
                int next=v(data,p==512?68:p);ok(next>=0&&next<data.length/size-1);
                p=(next+1)*size;remaining=size/4-1;
            }
            int id=v(data,p);ok(id>=0&&id<data.length/size-1);
            sectors.write(data,(1+id)*size,size);remaining--;p+=4;
        }
        fat=ints(sectors.toByteArray());
        byte[] dir=chain(raw,size,fat,v(raw,48),raw.length,size);
        for(int d=0;d+128<=dir.length;d+=128){
            if(dir[d+66]!=2&&dir[d+66]!=5)continue;
            int len=u(dir,d+64);ok(len>=2&&len<=64);
            String key=new String(dir,d,len-2,StandardCharsets.UTF_16LE);
            if(Arrays.asList("Root Entry","WordDocument","1Table","0Table").contains(key))
                directory.put(key,new int[]{v(dir,d+116),v(dir,d+120)});
        }
    }
    private byte[] file(String name){
        int[] e=directory.get(name);ok(e!=null);
        if(e[1]>=4096||name.equals("Root Entry"))return chain(raw,size,fat,e[0],e[1],size);
        int[] mini=ints(chain(raw,size,fat,v(raw,60),raw.length,size));
        return chain(file("Root Entry"),64,mini,e[0],e[1],0);
    }
    public static String read(byte[] data){
        try{
            ClassicWord doc=new ClassicWord(data);byte[] word=doc.file("WordDocument");
            int flags=u(word,10);ok(u(word,0)==0xa5ec&&(flags&0x8100)==0);
            byte[] table=doc.file((flags&0x200)==0?"0Table":"1Table");
            int p=v(word,418),end=p+v(word,422);
            int count=v(word,76);ok(count>0&&count<=80000&&p>=0&&end<=table.length);
            while(p<end&&table[p]==1)p+=3+u(table,p+1);
            ok(p<end&&table[p]==2);
            int len=v(table,p+1);p+=5;
            ok(len>=16&&len<=end-p&&(len-4)%12==0);
            int n=(len-4)/12;
            StringBuilder text=new StringBuilder();
            for(int i=0;i<n&&text.length()<count;i++){
                int start=v(table,p+4*i),stop=Math.min(count,v(table,p+4*i+4));
                ok(start==text.length()&&stop>=start);
                int bit=v(table,p+4*(n+1)+8*i+2);
                boolean ansi=(bit&0x40000000)!=0;
                int off=(bit&0x3fffffff)/(ansi?2:1);
                text.append(new String(word,off,(stop-start)*(ansi?1:2),ansi?Charset.forName("windows-1252"):StandardCharsets.UTF_16LE));
            }
            ok(text.length()==count);
            return text.toString().replace('\r','\n').replace('\u0007','\t').replaceAll("[\\x00-\\x08\\x0b-\\x1f]","").trim();
        }catch(IndexOutOfBoundsException e){throw new IllegalArgumentException("Damaged Word document. Select a DOCX copy.");}
    }
}

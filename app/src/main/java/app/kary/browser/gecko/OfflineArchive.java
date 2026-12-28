package app.kary.browser.gecko;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** App-private, self-contained PDF snapshots with an atomic metadata commit. */
final class OfflineArchive {
    static final long MAX_PDF_BYTES=128L*1024*1024;
    static final int MAX_PAGES=1000;
    private static final long RESERVED_BYTES=16L*1024*1024;
    private final File directory;
    interface Inspector { int inspect(File file)throws Exception; }
    static final class Entry {
        final String id,title,url;final long created,size;final int pages;
        Entry(String id,String title,String url,long created,long size,int pages){
            this.id=id;this.title=title;this.url=url;this.created=created;this.size=size;this.pages=pages;
        }
    }
    OfflineArchive(File directory){this.directory=directory;}
    static boolean validId(String id){return id!=null&&id.matches("[0-9a-f]{32}");}
    private File child(String id,String suffix){
        if(!validId(id))throw new IllegalArgumentException("잘못된 저장본 번호");
        return new File(directory,id+suffix);
    }
    File pdf(Entry e){return child(e.id,".pdf");}
    File thumb(Entry e){return child(e.id,".jpg");}
    private static String bounded(String text,int size){return text==null?"":text.length()<=size?text:text.substring(0,size);}
    private void createDir()throws IOException{
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("저장 폴더를 만들 수 없습니다.");
    }
    synchronized Entry save(InputStream input,String title,String url,long created,Inspector inspector)throws Exception{
        if(input==null)throw new IOException("페이지 저장 데이터가 없습니다.");
        if(!BrowserRules.webUrl(url)||url.length()>8192)throw new IOException("웹페이지 주소가 올바르지 않습니다.");
        createDir();
        String id=UUID.randomUUID().toString().replace("-","");
        File partial=child(id,".pdf.part"),target=child(id,".pdf"),meta=child(id,".meta"),metaPart=child(id,".meta.part");
        boolean committed=false;
        long total=0;
        try{
            try(FileOutputStream out=new FileOutputStream(partial)){
                byte[] buf=new byte[65536];int n;
                while((n=input.read(buf))!=-1){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("저장이 취소되었습니다.");
                    if(n==0)continue;
                    total+=n;
                    if(total>MAX_PDF_BYTES)throw new IOException("페이지 저장 한도(128 MiB)를 초과했습니다.");
                    if(directory.getUsableSpace()<RESERVED_BYTES)throw new IOException("기기 저장 공간이 부족합니다.");
                    out.write(buf,0,n);
                }
                out.getFD().sync();
            }
            if(!isPdf(partial))throw new IOException("올바른 PDF 저장본이 아닙니다.");
            int pages=inspector.inspect(partial);
            if(pages<1||pages>MAX_PAGES)throw new IOException("열 수 없거나 페이지 수가 너무 많습니다.");
            if(!partial.renameTo(target))throw new IOException("페이지 파일 저장에 실패했습니다.");
            String name=bounded(title,300).trim();if(name.isEmpty())name=bounded(url,300);
            Entry e=new Entry(id,name,url,created,total,pages);
            Properties props=new Properties();props.setProperty("id",id);props.setProperty("title",name);
            props.setProperty("url",url);props.setProperty("created",Long.toString(created));
            props.setProperty("size",Long.toString(total));props.setProperty("pages",Integer.toString(pages));
            try(FileOutputStream out=new FileOutputStream(metaPart)){
                Writer w=new OutputStreamWriter(out,StandardCharsets.UTF_8);props.store(w,"KARY offline page");w.flush();out.getFD().sync();
            }
            if(!metaPart.renameTo(meta))throw new IOException("페이지 정보 저장에 실패했습니다.");
            committed=true;return e;
        }finally{
            partial.delete();metaPart.delete();
            if(!committed){target.delete();meta.delete();}
        }
    }
    static boolean isPdf(File file){
        if(!file.isFile()||file.length()<5||file.length()>MAX_PDF_BYTES)return false;
        try(InputStream in=new FileInputStream(file)){
            return in.read()=='%'&&in.read()=='P'&&in.read()=='D'&&in.read()=='F'&&in.read()=='-';
        }catch(IOException e){return false;}
    }
    synchronized List<Entry> list(){
        File[] files=directory.listFiles();ArrayList<Entry> result=new ArrayList<>();
        if(files==null)return result;
        for(File f:files){
            String n=f.getName();if(!n.endsWith(".meta"))continue;
            String id=n.substring(0,n.length()-5);if(!validId(id)||f.length()>65536)continue;
            try(Reader r=new InputStreamReader(new FileInputStream(f),StandardCharsets.UTF_8)){
                Properties p=new Properties();p.load(r);
                if(!id.equals(p.getProperty("id")))continue;
                String url=p.getProperty("url",""),title=p.getProperty("title","");
                long created=Long.parseLong(p.getProperty("created")),size=Long.parseLong(p.getProperty("size"));
                int pages=Integer.parseInt(p.getProperty("pages"));
                File pdf=child(id,".pdf");
                if(!BrowserRules.webUrl(url)||url.length()>8192||size!=pdf.length()||!isPdf(pdf)||pages<1||pages>MAX_PAGES)continue;
                result.add(new Entry(id,title.isEmpty()?url:title,url,created,size,pages));
            }catch(Exception ignored){}
        }
        result.sort((a,b)->Long.compare(b.created,a.created));return result;
    }
    synchronized boolean delete(Entry entry){
        File pdf=pdf(entry);
        if(pdf.exists()&&!pdf.delete())return false;
        child(entry.id,".meta").delete();thumb(entry).delete();return true;
    }
    synchronized void cleanup(){
        File[] files=directory.listFiles();if(files==null)return;
        long cutoff=System.currentTimeMillis()-24L*60*60*1000;
        for(File file:files){
            String n=file.getName();int dot=n.indexOf('.');
            if(dot<0||file.lastModified()>cutoff)continue;
            String id=n.substring(0,dot);if(!validId(id))continue;
            if(n.endsWith(".part"))file.delete();
            else if((n.endsWith(".pdf")||n.endsWith(".jpg"))&&!child(id,".meta").exists())file.delete();
            else if(n.endsWith(".meta")&&!child(id,".pdf").exists())file.delete();
        }
    }
}

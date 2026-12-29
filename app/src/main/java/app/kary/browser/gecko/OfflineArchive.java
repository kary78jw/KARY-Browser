package app.kary.browser.gecko;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** App-private HTML snapshots with atomic metadata; legacy PDF files remain readable. */
final class OfflineArchive {
    static final long MAX_PDF_BYTES=128L*1024*1024;
    static final int MAX_PAGES=1000;
    static final long MAX_HTML_BYTES=32L*1024*1024;
    static final int MAX_THUMB_BYTES=256*1024;
    private static final long RESERVED_BYTES=16L*1024*1024;
    private final File directory;
    interface Inspector { int inspect(File file)throws Exception; }
    static final class Entry {
        final String id,title,url;final long created,size;final int pages,missing;final boolean html;
        Entry(String id,String title,String url,long created,long size,int pages,boolean html,int missing){
            this.id=id;this.title=title;this.url=url;this.created=created;this.size=size;this.pages=pages;this.html=html;this.missing=missing;
        }
    }
    OfflineArchive(File directory){this.directory=directory;}
    static boolean validId(String id){return id!=null&&id.matches("[0-9a-f]{32}");}
    private File child(String id,String suffix){
        if(!validId(id))throw new IllegalArgumentException("잘못된 저장본 번호");
        return new File(directory,id+suffix);
    }
    File pdf(Entry e){return child(e.id,".pdf");}
    File html(Entry e){return child(e.id,".html");}
    File data(Entry e){return e.html?html(e):pdf(e);}
    File thumb(Entry e){return child(e.id,".jpg");}
    private static String bounded(String text,int size){return text==null?"":text.length()<=size?text:text.substring(0,size);}
    private void createDir()throws IOException{
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("저장 폴더를 만들 수 없습니다.");
    }
    synchronized Entry save(InputStream input,String title,String url,long created,Inspector inspector)throws Exception{
        return saveInternal(input,title,url,created,inspector,false,0);
    }
    synchronized Entry saveHtml(InputStream input,String title,String url,long created,int missing)throws Exception{
        return saveInternal(input,title,url,created,null,true,Math.max(0,missing));
    }
    private Entry saveInternal(InputStream input,String title,String url,long created,Inspector inspector,boolean html,int missing)throws Exception{
        if(input==null)throw new IOException("페이지 저장 데이터가 없습니다.");
        if(!BrowserRules.webUrl(url)||url.length()>8192)throw new IOException("웹페이지 주소가 올바르지 않습니다.");
        createDir();
        String id=UUID.randomUUID().toString().replace("-","");
        String suffix=html?".html":".pdf";
        File partial=child(id,suffix+".part"),target=child(id,suffix),meta=child(id,".meta"),metaPart=child(id,".meta.part");
        boolean committed=false;
        long total=0;
        try{
            try(FileOutputStream out=new FileOutputStream(partial)){
                byte[] buf=new byte[65536];int n;
                while((n=input.read(buf))!=-1){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("저장이 취소되었습니다.");
                    if(n==0)continue;
                    total+=n;
                    if(total>(html?MAX_HTML_BYTES:MAX_PDF_BYTES))throw new IOException("페이지 저장 크기 한도를 초과했습니다.");
                    if(directory.getUsableSpace()<RESERVED_BYTES)throw new IOException("기기 저장 공간이 부족합니다.");
                    out.write(buf,0,n);
                }
                out.getFD().sync();
            }
            int pages=0;
            if(html){if(!isHtml(partial))throw new IOException("올바른 HTML 저장본이 아닙니다.");}
            else{if(!isPdf(partial))throw new IOException("올바른 PDF 저장본이 아닙니다.");pages=inspector.inspect(partial);
            if(pages<1||pages>MAX_PAGES)throw new IOException("열 수 없거나 페이지 수가 너무 많습니다.");}
            if(!partial.renameTo(target))throw new IOException("페이지 파일 저장에 실패했습니다.");
            String name=bounded(title,300).trim();if(name.isEmpty())name=bounded(url,300);
            Entry e=new Entry(id,name,url,created,total,pages,html,missing);
            Properties props=new Properties();props.setProperty("id",id);props.setProperty("title",name);
            props.setProperty("url",url);props.setProperty("created",Long.toString(created));
            props.setProperty("size",Long.toString(total));props.setProperty("pages",Integer.toString(pages));
            props.setProperty("format",html?"html":"pdf");props.setProperty("missing",Integer.toString(missing));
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
    // Thumbnails are optional, private sidecars. Never invalidate a saved page
    // if a preview cannot be produced, and never resurrect a deleted archive.
    synchronized boolean saveThumbnail(Entry e,byte[] jpeg){
        if(e==null||jpeg==null||jpeg.length<4||jpeg.length>MAX_THUMB_BYTES
            ||(jpeg[0]&255)!=255||(jpeg[1]&255)!=216||(jpeg[jpeg.length-2]&255)!=255||(jpeg[jpeg.length-1]&255)!=217)return false;
        if(!child(e.id,".meta").isFile()||!data(e).isFile())return false;
        File partial=child(e.id,".jpg.part"),target=thumb(e);
        try(FileOutputStream out=new FileOutputStream(partial)){out.write(jpeg);out.getFD().sync();}
        catch(IOException ex){partial.delete();return false;}
        try{return partial.renameTo(target);}finally{partial.delete();}
    }
    static boolean isPdf(File file){
        if(!file.isFile()||file.length()<5||file.length()>MAX_PDF_BYTES)return false;
        try(InputStream in=new FileInputStream(file)){
            return in.read()=='%'&&in.read()=='P'&&in.read()=='D'&&in.read()=='F'&&in.read()=='-';
        }catch(IOException e){return false;}
    }
    static boolean isHtml(File file){
        if(!file.isFile()||file.length()<16||file.length()>MAX_HTML_BYTES)return false;
        try(InputStream in=new FileInputStream(file)){
            byte[] prefix=new byte[15];int count=in.read(prefix);
            return count==15&&"<!DOCTYPE html>".equalsIgnoreCase(new String(prefix,StandardCharsets.US_ASCII));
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
                int pages=Integer.parseInt(p.getProperty("pages"));boolean html="html".equals(p.getProperty("format","pdf"));
                int missing=Math.max(0,Integer.parseInt(p.getProperty("missing","0")));
                File data=child(id,html?".html":".pdf");
                if(!BrowserRules.webUrl(url)||url.length()>8192||size!=data.length())continue;
                if(html?(!isHtml(data)||pages!=0):(!isPdf(data)||pages<1||pages>MAX_PAGES))continue;
                result.add(new Entry(id,title.isEmpty()?url:title,url,created,size,pages,html,missing));
            }catch(Exception ignored){}
        }
        result.sort((a,b)->Long.compare(b.created,a.created));
        // Preserve explicit user order, with newly saved entries first.
        List<String> order=readOrder();if(order.isEmpty())return result;
        LinkedHashMap<String,Entry> remaining=new LinkedHashMap<>();for(Entry e:result)remaining.put(e.id,e);
        ArrayList<Entry> known=new ArrayList<>();for(String id:order){Entry e=remaining.remove(id);if(e!=null)known.add(e);}
        ArrayList<Entry> merged=new ArrayList<>(remaining.values());merged.addAll(known);return merged;
    }
    private List<String> readOrder(){
        File file=new File(directory,"order.txt");ArrayList<String> ids=new ArrayList<>();
        if(!file.isFile()||file.length()>1024*1024)return ids;
        try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(file),StandardCharsets.US_ASCII))){
            String line;while((line=in.readLine())!=null)if(validId(line))ids.add(line);
        }catch(IOException ignored){ids.clear();}return ids;
    }
    synchronized boolean move(String source,String target){
        if(!validId(source)||!validId(target)||source.equals(target))return false;
        List<Entry> entries=list();int from=-1,to=-1;
        for(int i=0;i<entries.size();i++){String id=entries.get(i).id;if(source.equals(id))from=i;if(target.equals(id))to=i;}
        if(from<0||to<0)return false;entries.add(to,entries.remove(from));
        File file=new File(directory,"order.txt"),partial=new File(directory,"order.txt.part");
        try(FileOutputStream out=new FileOutputStream(partial)){
            for(Entry e:entries)out.write((e.id+"\n").getBytes(StandardCharsets.US_ASCII));out.getFD().sync();
        }catch(IOException ex){partial.delete();return false;}
        try{return partial.renameTo(file);}finally{partial.delete();}
    }
    synchronized boolean delete(Entry entry){
        File data=data(entry);
        if(data.exists()&&!data.delete())return false;
        child(entry.id,".meta").delete();thumb(entry).delete();return true;
    }
    synchronized void cleanup(){
        File[] files=directory.listFiles();if(files==null)return;
        long cutoff=System.currentTimeMillis()-24L*60*60*1000;
        for(File file:files){
            String n=file.getName();if(n.equals("order.txt.part")&&file.lastModified()<=cutoff){file.delete();continue;}int dot=n.indexOf('.');
            if(dot<0||file.lastModified()>cutoff)continue;
            String id=n.substring(0,dot);if(!validId(id))continue;
            if(n.endsWith(".part"))file.delete();
            else if((n.endsWith(".pdf")||n.endsWith(".html")||n.endsWith(".jpg"))&&!child(id,".meta").exists())file.delete();
            else if(n.endsWith(".meta")&&!child(id,".pdf").exists()&&!child(id,".html").exists())file.delete();
        }
    }
}

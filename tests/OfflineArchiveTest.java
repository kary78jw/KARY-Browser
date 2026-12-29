package app.kary.browser.gecko;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
public class OfflineArchiveTest {
    static int cases;
    static void check(boolean b){cases++;if(!b)throw new AssertionError("Failed case "+cases);}
    static InputStream stream(String text){return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));}
    static void reject(OfflineArchive a,String content,String url,OfflineArchive.Inspector inspector)throws Exception{
        int before=a.list().size();boolean denied=false;
        try(InputStream in=stream(content)){a.save(in,"Test",url,1,inspector);}catch(IOException expected){denied=true;}
        check(denied);check(a.list().size()==before);
    }
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("kary-archive-test").toFile();
        try{
            OfflineArchive a=new OfflineArchive(dir);check(a.list().isEmpty());
            OfflineArchive.Entry e;
            try(InputStream in=stream("%PDF-1.7\nfixture")){e=a.save(in,"한글 페이지","https://example.org/a",123,file->2);}
            check(e.pages==2&&e.created==123&&e.title.equals("한글 페이지"));
            check(OfflineArchive.validId(e.id)&&OfflineArchive.isPdf(a.pdf(e)));
            check(a.pdf(e).length()==e.size);
            check(new OfflineArchive(dir).list().get(0).url.equals("https://example.org/a"));
            try(InputStream in=stream("%PDF-1.7\nfixture2")){a.save(in,"두 번째","https://example.org/b",456,file->1);}
            check(a.list().get(0).created==456&&a.list().size()==2);
            reject(a,"not a pdf","https://example.org",f->1);
            reject(a,"%PDF-1.7\nx","file:///secret",f->1);
            reject(a,"%PDF-1.7\nx","https://example.org",f->0);
            reject(a,"%PDF-1.7\nx","https://example.org",f->1001);
            reject(a,"%PDF-1.7\nx","https://example.org",f->{throw new IOException("invalid PDF");});
            check(!OfflineArchive.validId("../file"));
            check(a.delete(e)&&a.list().size()==1&&!a.pdf(e).exists());
            String html="<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\"></head><body>한글 원본</body></html>";
            OfflineArchive.Entry h;
            try(InputStream in=stream(html)){h=a.saveHtml(in,"원본","https://example.org/html",789,2);}
            check(h.html&&h.pages==0&&h.missing==2&&OfflineArchive.isHtml(a.html(h)));
            check(!a.pdf(h).exists()&&Files.readString(a.html(h).toPath()).equals(html));
            byte[] jpeg={(byte)255,(byte)216,1,2,3,(byte)255,(byte)217};
            check(a.saveThumbnail(h,jpeg));
            check(Arrays.equals(Files.readAllBytes(a.thumb(h).toPath()),jpeg));
            check(!a.saveThumbnail(h,new byte[]{1,2,3,4}));
            check(!a.saveThumbnail(h,new byte[OfflineArchive.MAX_THUMB_BYTES+1]));
            check(new OfflineArchive(dir).thumb(h).isFile());
            OfflineArchive.Entry restored=new OfflineArchive(dir).list().get(0);
            check(restored.html&&restored.url.equals("https://example.org/html")&&restored.missing==2);
            int before=a.list().size();boolean denied=false;
            try(InputStream in=stream("not HTML")){a.saveHtml(in,"bad","https://example.org",1,0);}catch(IOException ex){denied=true;}
            check(denied&&a.list().size()==before);
            // Reorder by archive ID, preserving actual data and newest-first for new saves.
            OfflineArchive.Entry second=a.list().get(1);check(a.move(h.id,second.id));
            check(new OfflineArchive(dir).list().get(1).id.equals(h.id));
            check(!a.move(h.id,h.id)&&!a.move(h.id,"invalid"));
            OfflineArchive.Entry newest;try(InputStream in=stream(html)){newest=a.saveHtml(in,"new","https://example.org/new",999,0);}
            check(a.list().get(0).id.equals(newest.id)&&a.list().get(2).id.equals(h.id));
            check(a.delete(newest));check(a.list().get(0).id.equals(second.id));
            check(a.move(h.id,second.id)&&new OfflineArchive(dir).list().get(0).id.equals(h.id));
            check(a.delete(h)&&!a.html(h).exists()&&!a.thumb(h).exists()&&a.list().size()==1);
            check(!a.saveThumbnail(h,jpeg));
            check(Arrays.stream(dir.listFiles()).noneMatch(f->f.getName().endsWith(".part")));
            System.out.println(cases+" offline archive checks passed");
        }finally{for(File f:dir.listFiles())f.delete();dir.delete();}
    }
}

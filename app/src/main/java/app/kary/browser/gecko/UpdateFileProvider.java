package app.kary.browser.gecko;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** Non-exported, read-only provider. Only the system installer receives a single URI grant. */
public final class UpdateFileProvider extends ContentProvider {
    static File directory(android.content.Context c) {
        return new File(c.getFilesDir(), "verified_updates");
    }
    static Uri uri(android.content.Context c, File f) {
        if (!UpdatePolicy.validFileName(f.getName())) throw new IllegalArgumentException("Invalid APK file");
        return new Uri.Builder().scheme("content").authority(c.getPackageName()+".updates")
                .appendPath(f.getName()).build();
    }
    private File checked(Uri u) throws FileNotFoundException {
        if (getContext()==null || !"content".equals(u.getScheme()) ||
            !(getContext().getPackageName()+".updates").equals(u.getAuthority()) ||
            u.getPathSegments().size()!=1 || !UpdatePolicy.validFileName(u.getLastPathSegment()))
            throw new FileNotFoundException("Invalid update URI");
        File f=new File(directory(getContext()),u.getLastPathSegment());
        if(!f.isFile()) throw new FileNotFoundException("APK not found");
        return f;
    }
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri u){return "application/vnd.android.package-archive";}
    @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException("Read only");
        return ParcelFileDescriptor.open(checked(u),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u,String[] projection,String selection,String[] selectionArgs,String sortOrder){
        try{
            File f=checked(u);
            String[] requested=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
            MatrixCursor c=new MatrixCursor(requested);
            Object[] row=new Object[requested.length];
            for(int i=0;i<requested.length;i++){
                if(OpenableColumns.DISPLAY_NAME.equals(requested[i]))row[i]="KARY-Browser-update.apk";
                else if(OpenableColumns.SIZE.equals(requested[i]))row[i]=f.length();
            }
            c.addRow(row);return c;
        }catch(FileNotFoundException e){return null;}
    }
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException("Read only");}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException("Read only");}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException("Read only");}
}

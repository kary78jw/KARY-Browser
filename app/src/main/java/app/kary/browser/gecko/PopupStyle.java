package app.kary.browser.gecko;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.Window;

/** Shared rounded surface for app-owned popup windows and their secondary dialogs. */
final class PopupStyle {
    private static final int RADIUS_DP=24;
    private PopupStyle(){}
    static GradientDrawable background(Context context){
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(Color.WHITE);
        shape.setCornerRadius(RADIUS_DP*context.getResources().getDisplayMetrics().density);
        return shape;
    }
    private static void round(AlertDialog dialog){
        Window window=dialog.getWindow();
        if(window==null)return;
        window.setBackgroundDrawable(background(dialog.getContext()));
        View decor=window.getDecorView();
        decor.setClipToOutline(true);
    }
    // Preserve the platform's dialog behavior, actions, keyboard, and cancellation.
    static AlertDialog.Builder alert(Context context){
        return new AlertDialog.Builder(context){
            @Override public AlertDialog create(){
                AlertDialog dialog=super.create();round(dialog);return dialog;
            }
            @Override public AlertDialog show(){
                AlertDialog dialog=create();dialog.show();round(dialog);return dialog;
            }
        };
    }
}

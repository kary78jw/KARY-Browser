package app.kary.browser.gecko;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.view.WindowManager;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.Window;

/** Shared rounded surface for app-owned popup windows and their secondary dialogs. */
final class PopupStyle {
    private static final int RADIUS_DP=26;
    static final int LINE=0xffe1e9e8;
    static final float DIM=.36f;
    private PopupStyle(){}
    static GradientDrawable background(Context context){
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(Color.WHITE);
        shape.setCornerRadius(RADIUS_DP*context.getResources().getDisplayMetrics().density);
        shape.setStroke(Math.max(1,dp(context,1)),LINE);
        return shape;
    }
    private static int dp(Context context,int value){return Math.round(value*context.getResources().getDisplayMetrics().density);}
    private static GradientDrawable shape(Context context,int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(context,radius));return d;
    }
    static GradientDrawable card(Context context){
        GradientDrawable d=shape(context,0xfff5f8f8,16);d.setStroke(Math.max(1,dp(context,1)),LINE);return d;
    }
    static RippleDrawable pressable(Context context,int color,int radius){
        return new RippleDrawable(ColorStateList.valueOf(0x2265ddc5),shape(context,color,radius),shape(context,Color.WHITE,radius));
    }
    private static void round(AlertDialog dialog){
        Window window=dialog.getWindow();
        if(window==null)return;
        window.setBackgroundDrawable(background(dialog.getContext()));
        View decor=window.getDecorView();
        decor.setClipToOutline(true);
    }
    static void finishAlert(AlertDialog dialog){
        round(dialog);Window w=dialog.getWindow();if(w!=null){
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams attrs=w.getAttributes();
            attrs.dimAmount=DIM;w.setAttributes(attrs);
        }
        if(dialog.getButton(AlertDialog.BUTTON_POSITIVE)!=null)dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xff176b58);
        if(dialog.getButton(AlertDialog.BUTTON_NEGATIVE)!=null)dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(0xff596766);
    }
    // Preserve the platform's dialog behavior, actions, keyboard, and cancellation.
    static AlertDialog.Builder alert(Context context){
        return new AlertDialog.Builder(context){
            @Override public AlertDialog create(){
                AlertDialog dialog=super.create();round(dialog);return dialog;
            }
            @Override public AlertDialog show(){
                AlertDialog dialog=create();dialog.show();finishAlert(dialog);return dialog;
            }
        };
    }
}

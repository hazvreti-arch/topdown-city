package com.topdowncity.game;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

public class MainActivity extends Activity {
    private City3DView game;
    private Hud hud;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,WindowManager.LayoutParams.FLAG_FULLSCREEN);
        FrameLayout root=new FrameLayout(this);game=new City3DView(this);hud=new Hud();
        root.addView(game,new FrameLayout.LayoutParams(-1,-1));root.addView(hud,new FrameLayout.LayoutParams(-1,-1));setContentView(root);
    }
    @Override protected void onPause(){if(game!=null){game.save();game.onPause();}super.onPause();}
    @Override protected void onResume(){super.onResume();if(game!=null)game.onResume();}
    @Override protected void onDestroy(){if(game!=null)game.save();super.onDestroy();}

    private final class Hud extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private int joy=-1,gasPointer=-1;
        private float jx,jy,cx,cy;
        Hud(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        private void rounded(Canvas c,float l,float t,float r,float b,float radius,int color){p.setColor(color);c.drawRoundRect(l,t,r,b,radius,radius,p);}
        private void label(Canvas c,String s,float x,float y,float size,int color){p.setColor(color);p.setTextSize(size);p.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD));c.drawText(s,x,y,p);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float w=getWidth(),h=getHeight();
            rounded(c,18,18,245,116,18,0xd91a252c);label(c,"$ "+game.cash(),34,53,26,0xfff5f1df);
            rounded(c,34,68,225,82,7,0xff313d42);rounded(c,34,68,34+191*game.health()/100f,82,7,0xff41d99a);
            label(c,"HEALTH",34,104,13,0xffc4d1ce);
            for(int n=0;n<5;n++)label(c,n<(int)Math.ceil(game.wanted())?"★":"☆",getWidth()-195+n*27,48,23,n<(int)Math.ceil(game.wanted())?0xffffce58:0xff738087);
            rounded(c,w/2-215,18,w/2+215,60,15,0xd91a252c);label(c,"EASTSIDE  /  "+game.jobTitle()+"   "+game.jobSeconds()+"s",w/2-198,45,14,0xfff2ecd8);
            rounded(c,w-118,18,w-18,118,16,0xd91a252c);
            p.setColor(0xff596a67);c.drawCircle(w-68,68,41,p);p.setColor(0xff303c40);c.drawRect(w-73,30,w-63,106,p);c.drawRect(w-105,63,w-31,73,p);p.setColor(0xff50e3a0);c.drawCircle(w-68,68,5,p);
            rounded(c,20,h-152,186,h-18,22,0xd91a252c);label(c,"DRIVE",72,h-126,13,0xffc4d1ce);p.setColor(0x55899e9b);c.drawCircle(103,h-82,42,p);p.setColor(0xff8bf1c0);c.drawCircle(103+jx*27,h-82+jy*27,14,p);
            rounded(c,w-225,h-130,w-119,h-34,22,0xd91a252c);label(c,game.isDriving()?"EXIT":"ENTER",w-210,h-75,15,0xfff3efdf);
            rounded(c,w-108,h-130,w-18,h-34,22,0xd91a252c);label(c,game.isDriving()?"GAS":"ACTION",w-98,h-75,14,0xfff3efdf);
            rounded(c,w/2-66,h-74,w/2+66,h-25,18,0xd91a252c);label(c,"JOB",w/2-22,h-43,14,0xfff2d580);
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            int a=e.getActionMasked(),idx=e.getActionIndex(),id=e.getPointerId(idx);float x=e.getX(idx),y=e.getY(idx),w=getWidth(),h=getHeight();
            if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_POINTER_DOWN){
                if(x<230&&y>h-170){joy=id;setJoy(x,y,h);}
                else if(x>w-230&&y>h-160&&x<w-118){game.action();performClick();}
                else if(x>w-108&&y>h-160){gasPointer=id;game.setGas(true);performClick();}
                else if(x>w/2-70&&x<w/2+70&&y>h-90){game.startJob();performClick();}
                invalidate();return true;
            }
            if(a==MotionEvent.ACTION_MOVE){for(int i=0;i<e.getPointerCount();i++){int pid=e.getPointerId(i);if(pid==joy)setJoy(e.getX(i),e.getY(i),h);}invalidate();return true;}
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_POINTER_UP||a==MotionEvent.ACTION_CANCEL){
                if(id==joy){joy=-1;jx=jy=0;game.setJoy(0,0);}if(id==gasPointer){gasPointer=-1;game.setGas(false);}invalidate();return true;
            }
            return true;
        }
        private void setJoy(float x,float y,float h){jx=Math.max(-1,Math.min(1,(x-103)/62));jy=Math.max(-1,Math.min(1,(y-(h-82))/62));game.setJoy(jx,jy);}
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
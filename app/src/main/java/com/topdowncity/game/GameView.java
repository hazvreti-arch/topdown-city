package com.topdowncity.game;

import android.content.Context;
import android.graphics.*;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import java.util.ArrayList;
import java.util.Random;

public class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    private final SurfaceHolder holder;
    private Thread thread;
    private volatile boolean running = false;
    private volatile boolean paused = false;
    private final Paint p = new Paint(3);
    private final Random rng = new Random(8128);
    private final ArrayList<Car> cars = new ArrayList<>();
    private final ArrayList<Building> buildings = new ArrayList<>();
    private final ArrayList<Police> police = new ArrayList<>();
    private final ArrayList<Particle> particles = new ArrayList<>();
    private final ToneGenerator tones;
    private float px=900, py=900, vx, vy, angle=0, camX, camY, joyX, joyY;
    private float health=100, money=250, wanted=0, shake=0;
    private int weapon=0, mission=0, missionTicks=0, missionReward=0;
    private boolean inCar=false, firing=false, gas=false, brake=false, drift=false;
    private long last=System.nanoTime(), lastCrime=0;
    private int screenW=1280, screenH=720;
    private String toast="WELCOME TO EASTSIDE", missionText="find the glowing job marker";
    private long toastUntil=0;

    private static final int WORLD=3600, ROAD=520, BLOCK=720;
    private static final class Car { float x,y,a,speed,hp=100; int type,color; boolean occupied=false; Car(float x,float y,int t,int c){this.x=x;this.y=y;type=t;color=c;} }
    private static final class Building { float x,y,w,h; int color; Building(float x,float y,float w,float h,int c){this.x=x;this.y=y;this.w=w;this.h=h;color=c;} }
    private static final class Police { float x,y,a; Police(float x,float y){this.x=x;this.y=y;} }
    private static final class Particle { float x,y,vx,vy,life; int color; Particle(float x,float y,float vx,float vy,int c){this.x=x;this.y=y;this.vx=vx;this.vy=vy;life=1;color=c;} }

    public GameView(Context c) {
        super(c); holder=getHolder(); holder.addCallback(this);
        setFocusable(true);
        ToneGenerator tg;
        try { tg=new ToneGenerator(AudioManager.STREAM_MUSIC,45); } catch(Exception e){tg=null;}
        tones=tg;
        generateCity();
    }
    private void generateCity() {
        int[] colors={Color.rgb(93,103,111),Color.rgb(126,111,94),Color.rgb(89,113,105),Color.rgb(111,103,125),Color.rgb(142,126,101)};
        for(int by=0;by<5;by++) for(int bx=0;bx<5;bx++) {
            float ox=bx*BLOCK+70, oy=by*BLOCK+70;
            for(int k=0;k<4;k++) {
                float x=ox+(k%2)*270, y=oy+(k/2)*270;
                buildings.add(new Building(x,y,210+rng.nextInt(35),205+rng.nextInt(40),colors[rng.nextInt(colors.length)]));
            }
        }
        int[] cc={Color.rgb(205,66,55),Color.rgb(52,116,180),Color.rgb(226,185,57),Color.rgb(45,48,55),Color.rgb(65,140,105)};
        for(int i=0;i<45;i++) {
            float x=120+rng.nextInt(WORLD-240), y=120+rng.nextInt(WORLD-240);
            int t=i%4;
            if(t==0) x=(float)(Math.round(x/BLOCK)*BLOCK+100+rng.nextInt(280));
            else y=(float)(Math.round(y/BLOCK)*BLOCK+100+rng.nextInt(280));
            cars.add(new Car(x,y,t,cc[rng.nextInt(cc.length)]));
        }
    }
    @Override public void surfaceCreated(SurfaceHolder h){resumeGame();}
    @Override public void surfaceChanged(SurfaceHolder h,int f,int w,int he){screenW=w;screenH=he;}
    @Override public void surfaceDestroyed(SurfaceHolder h){pauseGame();}
    public void pauseGame(){paused=true; running=false; if(thread!=null){try{thread.join(300);}catch(Exception ignored){}}}
    public void resumeGame(){if(!running){paused=false;running=true;thread=new Thread(this,"city-loop");thread.start();}}
    public void stopGame(){running=false;if(tones!=null)tones.release();}
    @Override public void run(){
        while(running){
            long now=System.nanoTime(); float dt=Math.min(.04f,(now-last)/1_000_000_000f); last=now;
            update(dt); drawFrame();
            try{Thread.sleep(16);}catch(InterruptedException ignored){}
        }
    }
    private void update(float dt){
        if(inCar){
            Car c=playerCar();
            if(c!=null){
                if(gas)c.speed+=230*dt; if(brake)c.speed-=330*dt;
                c.speed*=drift?.986f:.972f; c.speed=Math.max(-100,Math.min(360,c.speed));
                if(Math.abs(c.speed)>5)c.a+=joyX*dt*(drift?2.8f:1.8f);
                c.x+= (float)Math.cos(c.a)*c.speed*dt; c.y+=(float)Math.sin(c.a)*c.speed*dt;
                c.x=clamp(c.x,30,WORLD-30);c.y=clamp(c.y,30,WORLD-30);
                px=c.x;py=c.y;angle=c.a;
                if(Math.abs(c.speed)>220 && rng.nextFloat()<dt*2) particles.add(new Particle(px,py, -vx*.1f,-vy*.1f,Color.GRAY));
            }
        } else {
            vx=joyX*185;vy=joyY*185; px+=vx*dt;py+=vy*dt; px=clamp(px,25,WORLD-25);py=clamp(py,25,WORLD-25);
            if(Math.abs(joyX)+Math.abs(joyY)>.1f)angle=(float)Math.atan2(joyY,joyX);
        }
        for(Car c:cars) if(!c.occupied && c.type!=1 && rng.nextFloat()<dt*.05f){c.a+=(rng.nextFloat()-.5f)*dt;c.x+=Math.cos(c.a)*c.speed*dt;c.y+=Math.sin(c.a)*c.speed*dt;}
        while(wanted>=1 && police.size()<Math.min(12,(int)wanted*2)) police.add(new Police(clamp(px+(rng.nextFloat()-.5f)*900,30,WORLD-30),clamp(py-650-rng.nextFloat()*250,30,WORLD-30)));
        for(Police cop:police){float a=(float)Math.atan2(py-cop.y,px-cop.x);cop.a=a;float d=(wanted>=4?165:115)*dt;cop.x+=Math.cos(a)*d;cop.y+=Math.sin(a)*d;}
        for(Particle q:particles){q.x+=q.vx*dt*60;q.y+=q.vy*dt*60;q.life-=dt*1.7f;} 
        for(int i=particles.size()-1;i>=0;i--)if(particles.get(i).life<=0)particles.remove(i);
        if(firing){firePulse();firing=false;}
        if(mission>0){
            missionTicks++;
            boolean clear=true;
            for(Police cop:police) if(Math.hypot(cop.x-px,cop.y-py)<520){clear=false;break;}
            if(clear && missionTicks>150){
                wanted=Math.max(0,wanted-dt*.22f);
                if(wanted<.15f){
                    int reward=missionReward;money+=reward;mission=0;missionReward=0;notify("JOB COMPLETE  +$"+reward);
                }
            }
            if(missionTicks>3600){mission=0;missionReward=0;notify("JOB FAILED");}
        }
        if(!inCar && !police.isEmpty() && rng.nextFloat()<dt*.7f){
            for(Police cop:police) if(Math.hypot(cop.x-px,cop.y-py)<34){
                health=Math.max(0,health-8);
                shake=5;
                if(health<=0){health=100;money=Math.max(0,money-100);wanted=Math.max(0,wanted-1);px=900;py=900;notify("BUSTED  -$100");}
                break;
            }
        }
        if(shake>0)shake=Math.max(0,shake-dt*20);
        camX=px-screenW/2f;camY=py-screenH/2f;
    }
    private Car playerCar(){for(Car c:cars)if(c.occupied)return c;return null;}
    private void firePulse(){
        if(tones!=null)tones.startTone(ToneGenerator.TONE_PROP_BEEP,65);
        float range=weapon==0?65:weapon==1?360:weapon==2?260:520;
        for(Police cop:police){float d=(float)Math.hypot(cop.x-px,cop.y-py);if(d<range){cop.x+=Math.cos(angle)*55;cop.y+=Math.sin(angle)*55;shake=3;}}
        for(int i=0;i<(weapon==2?8:1);i++){float a=angle+(weapon==2?(rng.nextFloat()-.5f)*.55f:0);particles.add(new Particle(px+(float)Math.cos(a)*30,py+(float)Math.sin(a)*30,(float)Math.cos(a)*5,(float)Math.sin(a)*5,Color.YELLOW));}
        if(wanted<5)wanted=Math.min(5,wanted+.15f);
    }
    private void notify(String s){toast=s;toastUntil=System.currentTimeMillis()+1800;}
    private float clamp(float v,float a,float b){return Math.max(a,Math.min(b,v));}
    private void drawFrame(){
        if(!holder.getSurface().isValid())return;
        Canvas c=holder.lockCanvas();if(c==null)return;
        screenW=c.getWidth();screenH=c.getHeight();
        c.drawColor(Color.rgb(47,83,65));
        c.save();float sx=shake>0?(rng.nextFloat()-.5f)*shake:0, sy=shake>0?(rng.nextFloat()-.5f)*shake:0;
        c.translate(-camX+sx,-camY+sy);
        drawCity(c);drawCars(c);drawPolice(c);drawParticles(c);drawPlayer(c);
        c.restore();drawHud(c);
        holder.unlockCanvasAndPost(c);
    }
    private void drawCity(Canvas c){
        p.setColor(Color.rgb(52,57,61));c.drawRect(0,0,WORLD,WORLD,p);
        // wide avenue grid with sidewalks, asphalt and lane markings
        for(int i=0;i<=WORLD;i+=BLOCK){
            p.setColor(Color.rgb(113,112,103));c.drawRect(i-18,0,i+18,WORLD,p);c.drawRect(0,i-18,WORLD,i+18,p);
            p.setColor(Color.rgb(42,45,49));c.drawRect(i-250,0,i+250,WORLD,p);c.drawRect(0,i-250,WORLD,i+250,p);
            p.setColor(Color.rgb(207,190,132));p.setStrokeWidth(3);
            for(int y=0;y<WORLD;y+=70)c.drawLine(i-5,y,i-5,y+30,p);
            for(int x=0;x<WORLD;x+=70)c.drawLine(x,i-5,x+30,i-5,p);
        }
        // canal and pocket park
        p.setColor(Color.rgb(35,112,145));c.drawRect(3020,0,3190,WORLD,p);
        p.setColor(Color.rgb(80,132,77));c.drawRect(80,2250,430,2660,p);
        for(int i=0;i<10;i++){p.setColor(Color.rgb(40,95,53));c.drawCircle(115+(i%4)*82,2300+(i/4)*120,22,p);}
        for(Building b:buildings){
            p.setColor(0x55000000);c.drawRoundRect(b.x+18,b.y+22,b.x+b.w+18,b.y+b.h+22,8,8,p);
            p.setColor(Color.rgb(42,45,49));c.drawRect(b.x-10,b.y-10,b.x+b.w+10,b.y+b.h+10,p);
            p.setColor(b.color);c.drawRect(b.x,b.y,b.x+b.w,b.y+b.h,p);
            p.setColor(adjust(b.color,1.25f));Path roof=new Path();roof.moveTo(b.x,b.y);roof.lineTo(b.x+22,b.y-24);roof.lineTo(b.x+b.w+22,b.y-24);roof.lineTo(b.x+b.w,b.y);roof.close();c.drawPath(roof,p);
            p.setColor(0xFF343A40);c.drawRect(b.x+25,b.y+30,b.x+b.w-25,b.y+38,p);
            p.setColor(0xFF9DB3B8);for(int x=0;x<3;x++)for(int y=0;y<2;y++)c.drawRect(b.x+25+x*55,b.y+65+y*55,b.x+47+x*55,b.y+86+y*55,p);
        }
        // mission marker
        float mx=2600,my=2600;p.setColor(0x5539F2A2);c.drawCircle(mx,my,60+(float)Math.sin(System.currentTimeMillis()/180.0)*9,p);
        p.setColor(Color.rgb(70,255,175));p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);c.drawCircle(mx,my,30,p);p.setStyle(Paint.Style.FILL);
    }
    private int adjust(int color,float f){return Color.rgb(Math.min(255,(int)(Color.red(color)*f)),Math.min(255,(int)(Color.green(color)*f)),Math.min(255,(int)(Color.blue(color)*f)));}
    private void drawCars(Canvas c){for(Car v:cars){c.save();c.translate(v.x,v.y);c.rotate((float)Math.toDegrees(v.a));p.setColor(0x66000000);c.drawRoundRect(-24,-13,28,16,8,8,p);p.setColor(v.color);c.drawRoundRect(-25,-15,25,15,7,7,p);p.setColor(0xFFB7D1D7);c.drawRect(-7,-11,12,11,p);p.setColor(Color.BLACK);c.drawRect(-17,-18,-5,-13,p);c.drawRect(9,-18,19,-13,p);c.drawRect(-17,13,-5,18,p);c.drawRect(9,13,19,18,p);if(v.type==1){p.setColor(Color.WHITE);c.drawRect(-4,-14,5,14,p);p.setColor(Color.RED);c.drawRect(-4,-19,4,-15,p);}c.restore();}}
    private void drawPolice(Canvas c){for(Police cop:police){c.save();c.translate(cop.x,cop.y);c.rotate((float)Math.toDegrees(cop.a));p.setColor(Color.rgb(42,91,160));c.drawRoundRect(-25,-15,25,15,7,7,p);p.setColor(Color.WHITE);c.drawRect(-8,-12,8,12,p);p.setColor(Color.RED);c.drawRect(-5,-19,5,-15,p);c.restore();}}
    private void drawPlayer(Canvas c){if(inCar)return;c.save();c.translate(px,py);c.rotate((float)Math.toDegrees(angle));p.setColor(0x66000000);c.drawOval(-14,-8,17,12,p);p.setColor(Color.rgb(236,174,117));c.drawCircle(0,0,10,p);p.setColor(Color.rgb(34,42,55));c.drawRect(-8,7,8,18,p);p.setColor(Color.WHITE);c.drawRect(3,-3,18,2,p);c.restore();}
    private void drawParticles(Canvas c){for(Particle q:particles){p.setColor(q.color);p.setAlpha((int)(255*q.life));c.drawCircle(q.x,q.y,3+4*(1-q.life),p);}p.setAlpha(255);}
    private void drawHud(Canvas c){
        float w=c.getWidth(),h=c.getHeight();p.setColor(0xCC101820);c.drawRoundRect(15,14,245,106,16,16,p);
        p.setColor(Color.WHITE);p.setTextSize(22);c.drawText("$ "+(int)money,30,43,p);p.setColor(0xFF35434A);c.drawRoundRect(30,57,215,72,8,8,p);p.setColor(0xFF40D58A);c.drawRoundRect(30,57,30+185*health/100,72,8,8,p);
        p.setColor(Color.WHITE);p.setTextSize(18);c.drawText("HP",30,94,p);
        p.setTextSize(24);for(int i=0;i<5;i++){p.setColor(i<wanted?Color.YELLOW:0xFF59616A);c.drawText("★",w-165+i*27,42,p);}
        // minimap
        p.setColor(0xDD101820);c.drawCircle(w-78,115,61,p);p.setColor(0xFF68777B);c.drawCircle(w-78,115,49,p);p.setColor(0xFF313A40);c.drawRect(w-83,69,w-73,161,p);c.drawRect(w-124,110,w-32,120,p);p.setColor(Color.GREEN);c.drawCircle(w-78,115,5,p);
        p.setColor(0xCC101820);c.drawRoundRect(15,h-120,175,h-18,18,18,p);p.setColor(Color.WHITE);p.setTextSize(15);c.drawText("MOVE",62,h-100,p);p.setColor(0x667F9299);c.drawCircle(92,h-66,36,p);p.setColor(0xFFBDE8D2);c.drawCircle(92+joyX*24,h-66+joyY*24,12,p);
        button(c,w-245,h-105,"FIRE");button(c,w-145,h-105,inCar?"EXIT":"ENTER");button(c,w-245,h-32,"SWAP");
        if(inCar){button(c,w-350,h-105,"GAS");button(c,w-350,h-32,"DRIFT");p.setColor(0xFFFFD166);p.setTextSize(15);c.drawText("SPEED "+(int)Math.abs((playerCar()!=null?playerCar().speed:0)),w-350,h-116,p);}
        p.setColor(Color.WHITE);p.setTextSize(16);c.drawText("GADGET "+(weapon+1),w-245,h-140,p);
        if(mission>0){p.setColor(0xFF40D58A);p.setTextSize(14);c.drawText("ESCAPE "+Math.max(0,60-missionTicks/60)+"s",w/2-42,116,p);}
        if(System.currentTimeMillis()<toastUntil){p.setColor(0xDD101820);c.drawRoundRect(w/2-170,18,w/2+170,62,12,12,p);p.setColor(Color.WHITE);p.setTextSize(18);c.drawText(toast,w/2-145,47,p);}
        if(mission>0){p.setColor(Color.WHITE);p.setTextSize(17);c.drawText(missionText,w/2-160,90,p);}
        else {p.setColor(0xFFBDE8D2);p.setTextSize(14);c.drawText("JOB MARKER: EAST DOCKS",w/2-100,h-20,p);}
    }
    private void button(Canvas c,float x,float y,String s){p.setColor(0xCC15232B);c.drawRoundRect(x,y,x+88,y+66,14,14,p);p.setColor(Color.WHITE);p.setTextSize(14);c.drawText(s,x+12,y+38,p);}
    @Override public boolean onTouchEvent(MotionEvent e){
        float x=e.getX(),y=e.getY(),w=getWidth(),h=getHeight();int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){joyX=joyY=0;firing=gas=brake=drift=false;return true;}
        if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_MOVE){
            if(x<190 && y>h-150){joyX=clamp((x-92)/55,-1,1);joyY=clamp((y-(h-66))/55,-1,1);}
            else if(x>w-260 && y>h-135 && y<h-35){if(x>w-245&&x<w-155){firing=true;}else if(x>w-145){toggleCar();}else if(x>w-350&&inCar){gas=true;}}
            else if(x>w-270&&y>h-40){weapon=(weapon+1)%4;notify("GADGET "+(weapon+1));}
            else if(x>w-370&&x<w-260&&inCar){drift=true;}
            else if(x>w/2-100&&x<w/2+100&&y>h-80){startMission();}
        }
        return true;
    }
    private void toggleCar(){
        if(inCar){Car c=playerCar();if(c!=null){c.occupied=false;px+=35;py+=35;}inCar=false;notify("ON FOOT");return;}
        Car best=null;float bd=95;for(Car c:cars){float d=(float)Math.hypot(c.x-px,c.y-py);if(d<bd){bd=d;best=c;}}
        if(best!=null){best.occupied=true;best.a=angle;inCar=true;notify("VEHICLE ACQUIRED");}else notify("NO VEHICLE NEARBY");
    }
    private void startMission(){if(mission>0)return;mission=1;missionTicks=0;missionReward=500;wanted=Math.max(wanted,1.15f);missionText="LOSE THE PATROL  |  REWARD $500";notify("JOB STARTED  |  LOSE THE PATROL");}
}

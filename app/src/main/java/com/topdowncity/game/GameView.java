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

/** A self-contained, landscape touch game. All art is drawn locally with Canvas. */
public class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    private final SurfaceHolder holder;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random(8128);
    private final ArrayList<Car> cars = new ArrayList<>();
    private final ArrayList<Building> buildings = new ArrayList<>();
    private final ArrayList<Cop> cops = new ArrayList<>();
    private final ArrayList<Particle> particles = new ArrayList<>();
    private Thread loop;
    private volatile boolean running;
    private volatile boolean paused;
    private ToneGenerator tones;
    private int sw=1280, sh=720, moveId=-1, holdId=-1;
    private float joyX, joyY, px=900, py=900, vx, vy, angle;
    private float camX, camY, health=100, cash=250, wanted, shake;
    private boolean inCar, gas, drift, firing, showMap;
    private int weapon, jobStage, jobTicks, jobReward=500, jobType, jobLeg, completedJobs;
    private float targetX=2600,targetY=2600; private String targetName="EAST DOCKS";
    private long last=System.nanoTime(), lastHit, lastShot, toastUntil;
    private String toast="WELCOME TO EASTSIDE";
    private static final int WORLD=3600, BLOCK=720;

    private static final class Car {
        float x,y,a,speed,hp=100; int color,kind; boolean occupied,traffic;
        Car(float x,float y,int kind,int color,boolean traffic){this.x=x;this.y=y;this.kind=kind;this.color=color;this.traffic=traffic;}
    }
    private static final class Building {
        float x,y,w,h; int color; String sign;
        Building(float x,float y,float w,float h,int color,String sign){this.x=x;this.y=y;this.w=w;this.h=h;this.color=color;this.sign=sign;}
    }
    private static final class Cop {
        float x,y,a,stun; Cop(float x,float y){this.x=x;this.y=y;}
    }
    private static final class Particle {
        float x,y,vx,vy,life; int color;
        Particle(float x,float y,float vx,float vy,int color){this.x=x;this.y=y;this.vx=vx;this.vy=vy;this.color=color;life=1;}
    }

    public GameView(Context context) {
        super(context); holder=getHolder(); holder.addCallback(this); setFocusable(true);
        try { tones=new ToneGenerator(AudioManager.STREAM_MUSIC,35); } catch(Exception ignored) {}
        buildCity();
        android.content.SharedPreferences save=context.getSharedPreferences("eastside_save",Context.MODE_PRIVATE);
        cash=save.getInt("cash",250);completedJobs=save.getInt("jobs",0);
    }
    private void buildCity(){
        int[] palette={0xff78817b,0xff9c8069,0xff727b91,0xffa58f61,0xff637f76,0xff87758e};
        String[] names={"MOTEL","MARKET","GARAGE","CAFE","ARCADE","DEPOT"};
        for(int by=0;by<5;by++) for(int bx=0;bx<5;bx++) for(int n=0;n<4;n++){
            float x=bx*BLOCK+72+(n%2)*280, y=by*BLOCK+72+(n/2)*280;
            buildings.add(new Building(x,y,224+random.nextInt(32),218+random.nextInt(34),
                palette[random.nextInt(palette.length)],names[random.nextInt(names.length)]));
        }
        int[] paint={0xffd65b4e,0xff4a89b8,0xffe0b34c,0xff414951,0xff4b987a,0xffd4d1c4,0xff925b9e};
        for(int i=0;i<58;i++){
            float x=160+random.nextInt(WORLD-320),y=160+random.nextInt(WORLD-320);
            boolean vertical=(i%2==0);
            if(vertical)x=Math.round(x/BLOCK)*BLOCK+65+random.nextInt(370);
            else y=Math.round(y/BLOCK)*BLOCK+65+random.nextInt(370);
            Car c=new Car(x,y,i%5,paint[random.nextInt(paint.length)],i<17);
            c.a=vertical?(random.nextBoolean()?1.5708f:-1.5708f):(random.nextBoolean()?0:3.1415f);
            c.speed=c.traffic?55+random.nextInt(45):0;
            cars.add(c);
        }
    }
    @Override public void surfaceCreated(SurfaceHolder h){resumeGame();}
    @Override public void surfaceChanged(SurfaceHolder h,int format,int width,int height){sw=width;sh=height;}
    @Override public void surfaceDestroyed(SurfaceHolder h){pauseGame();}
    public void pauseGame(){running=false;if(loop!=null){try{loop.join(500);}catch(InterruptedException ignored){Thread.currentThread().interrupt();}}}
    public void resumeGame(){if(!running){running=true;paused=false;last=System.nanoTime();loop=new Thread(this,"eastside-game");loop.start();}}
    public void stopGame(){running=false;getContext().getSharedPreferences("eastside_save",Context.MODE_PRIVATE).edit().putInt("cash",(int)cash).putInt("jobs",completedJobs).apply();if(tones!=null){tones.release();tones=null;}}
    @Override public void run(){
        while(running){
            long now=System.nanoTime();float dt=Math.min(.04f,(now-last)/1_000_000_000f);last=now;
            step(dt);render();
            try{Thread.sleep(16);}catch(InterruptedException ignored){Thread.currentThread().interrupt();}
        }
    }
    private float clamp(float n,float lo,float hi){return Math.max(lo,Math.min(hi,n));}
    private Car playerCar(){for(Car c:cars)if(c.occupied)return c;return null;}
    private void step(float dt){
        if(paused)return;
        if(inCar){
            Car c=playerCar();
            if(c!=null){
                if(gas)c.speed+=310*dt;
                c.speed*=drift?.990f:.975f;c.speed=clamp(c.speed,-100,410);
                if(Math.abs(c.speed)>8)c.a+=joyX*dt*(drift?3.4f:2.15f);
                c.x+=Math.cos(c.a)*c.speed*dt;c.y+=Math.sin(c.a)*c.speed*dt;
                c.x=clamp(c.x,28,WORLD-28);c.y=clamp(c.y,28,WORLD-28);
                px=c.x;py=c.y;angle=c.a;
                if(Math.abs(c.speed)>220 && random.nextFloat()<dt*3)particles.add(new Particle(px,py,0,0,0xffd7c7a1));
                for(Car other:cars)if(other!=c && Math.hypot(other.x-px,other.y-py)<38 && Math.abs(c.speed)>90){
                    c.speed*=-.25f;c.hp-=8;other.speed+=c.speed*.35f;shake=7;pop(px,py,0xffffc06b,7);
                    if(c.hp<=0){c.occupied=false;inCar=false;health=Math.max(1,health-25);message("CAR WRECKED");}
                    break;
                }
            }
        }else{
            vx=joyX*205;vy=joyY*205;px=clamp(px+vx*dt,24,WORLD-24);py=clamp(py+vy*dt,24,WORLD-24);
            if(Math.abs(joyX)+Math.abs(joyY)>.12f)angle=(float)Math.atan2(joyY,joyX);
        }
        for(Car c:cars)if(c.traffic&&!c.occupied){
            c.x+=Math.cos(c.a)*c.speed*dt;c.y+=Math.sin(c.a)*c.speed*dt;
            if(c.x<0||c.x>WORLD)c.a=(float)(Math.PI-c.a);
            if(c.y<0||c.y>WORLD)c.a=-c.a;
            c.x=clamp(c.x,20,WORLD-20);c.y=clamp(c.y,20,WORLD-20);
        }
        while(wanted>=1 && cops.size()<Math.min(10,(int)Math.ceil(wanted*2))){
            float a=random.nextFloat()*6.28f;
            cops.add(new Cop(clamp(px+(float)Math.cos(a)*680,30,WORLD-30),clamp(py+(float)Math.sin(a)*680,30,WORLD-30)));
        }
        for(int i=cops.size()-1;i>=0;i--){
            Cop cop=cops.get(i);if(cop.stun>0){cop.stun-=dt;continue;}
            cop.a=(float)Math.atan2(py-cop.y,px-cop.x);
            float speed=inCar?190:125;cop.x+=Math.cos(cop.a)*speed*dt;cop.y+=Math.sin(cop.a)*speed*dt;
            if(Math.hypot(cop.x-px,cop.y-py)<34 && System.currentTimeMillis()-lastHit>850){
                health-=inCar?4:13;lastHit=System.currentTimeMillis();shake=6;pop(px,py,0xffff7070,5);
                if(health<=0){health=100;cash=Math.max(0,cash-125);wanted=Math.max(0,wanted-1);cops.clear();px=900;py=900;inCar=false;message("BUSTED  -$125");}
            }
            if(wanted<.7f && Math.hypot(cop.x-px,cop.y-py)>1000)cops.remove(i);
        }
        if(firing && System.currentTimeMillis()-lastShot>260){pulse();lastShot=System.currentTimeMillis();}
        if(jobStage==1){
            jobTicks++;
            if(jobType==0){
                boolean clear=true;for(Cop cop:cops)if(Math.hypot(cop.x-px,cop.y-py)<600){clear=false;break;}
                if(clear && jobTicks>120)wanted=Math.max(0,wanted-dt*.34f);
                if(wanted<.15f && jobTicks>180)finishJob();
            }else if(Math.hypot(targetX-px,targetY-py)<95){
                if(jobType==2 && jobLeg==0){jobLeg=1;targetX=2820;targetY=1400;targetName="NORTH GARAGE";message("PICKUP SECURED  •  DELIVER IT");}else finishJob();
            }
            if(jobTicks>(jobType==0?5400:7200)){jobStage=0;message("JOB FAILED  •  TRY AGAIN");}
        }
        for(int i=particles.size()-1;i>=0;i--){Particle q=particles.get(i);q.x+=q.vx*dt;q.y+=q.vy*dt;q.life-=dt*1.8f;if(q.life<=0)particles.remove(i);}
        shake=Math.max(0,shake-dt*18);camX=px-sw/2f;camY=py-sh/2f;
    }
    private void pop(float x,float y,int color,int amount){
        for(int i=0;i<amount;i++){double a=random.nextDouble()*6.28;float v=25+random.nextFloat()*100;particles.add(new Particle(x,y,(float)Math.cos(a)*v,(float)Math.sin(a)*v,color));}
    }
    private void pulse(){
        wanted=Math.min(5,wanted+.22f);if(tones!=null)tones.startTone(ToneGenerator.TONE_PROP_BEEP,45);
        float range=weapon==0?85:weapon==1?300:weapon==2?230:430;
        for(Cop cop:cops)if(Math.hypot(cop.x-px,cop.y-py)<range){cop.stun=weapon==2?2.4f:1.1f;cop.x+=Math.cos(angle)*45;cop.y+=Math.sin(angle)*45;pop(cop.x,cop.y,0xffffd36b,4);}
        pop((float)(px+Math.cos(angle)*32),(float)(py+Math.sin(angle)*32),0xffffe08a,3);
    }
    private void message(String text){toast=text;toastUntil=System.currentTimeMillis()+2100;}
    private void toggleCar(){
        if(inCar){Car c=playerCar();if(c!=null){c.occupied=false;px=clamp((float)(px+Math.cos(angle+1.57f)*42),20,WORLD-20);py=clamp((float)(py+Math.sin(angle+1.57f)*42),20,WORLD-20);}inCar=false;message("ON FOOT");return;}
        Car best=null;float distance=100;for(Car c:cars){float d=(float)Math.hypot(c.x-px,c.y-py);if(!c.occupied&&d<distance){best=c;distance=d;}}
        if(best==null){message("GET CLOSER TO A CAR");return;}
        best.traffic=false;best.occupied=true;best.a=angle;inCar=true;message("RIDE READY");
    }
    private void finishJob(){
        cash+=jobReward;completedJobs++;jobStage=0;
        getContext().getSharedPreferences("eastside_save",Context.MODE_PRIVATE).edit().putInt("cash",(int)cash).putInt("jobs",completedJobs).apply();
        message("JOB COMPLETE  +$"+jobReward);
    }
    private void startJob(){
        if(jobStage!=0){message("FINISH YOUR CURRENT JOB");return;}
        jobStage=1;jobTicks=0;jobLeg=0;jobType=completedJobs%3;
        if(jobType==0){jobReward=500;wanted=Math.max(1.2f,wanted);targetName="ANYWHERE SAFE";message("GETAWAY  •  LOSE THE PATROL  •  $500");}
        else if(jobType==1){jobReward=350;targetX=2600;targetY=2600;targetName="EAST DOCKS";message("COURIER RUN  •  DELIVER TO EAST DOCKS  •  $350");}
        else{jobReward=650;targetX=1050;targetY=2780;targetName="OLD TOWN PICKUP";message("HOT DELIVERY  •  PICKUP IN OLD TOWN  •  $650");}
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        int action=e.getActionMasked(),index=e.getActionIndex(),id=e.getPointerId(index);
        float x=e.getX(index),y=e.getY(index);
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN){
            if(x<205&&y>sh-165){moveId=id;setJoy(x,y);}
            else if(x>sw-135&&y<70){paused=!paused;message(paused?"PAUSED":"BACK IN");}
            else if(y>sh-140&&y<sh+12&&x>sw-360){
                if(inCar&&x>sw-350&&x<sw-262){holdId=id;gas=y<sh-70;drift=y>=sh-70;}
                else if(x>sw-242&&x<sw-154){if(y<sh-70)toggleCar();else{weapon=(weapon+1)%4;message("GADGET "+(weapon+1));}}
                else if(x>sw-137&&x<sw-49){holdId=id;if(!inCar)firing=true;else gas=true;}
            }else if(x>sw/2f-120&&x<sw/2f+120&&y>sh-90)startJob();
            return true;
        }
        if(action==MotionEvent.ACTION_MOVE){
            for(int i=0;i<e.getPointerCount();i++){int pid=e.getPointerId(i);if(pid==moveId)setJoy(e.getX(i),e.getY(i));}
            return true;
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP||action==MotionEvent.ACTION_CANCEL){
            if(id==moveId){moveId=-1;joyX=joyY=0;}
            if(id==holdId){holdId=-1;gas=false;drift=false;firing=false;}
            return true;
        }
        return true;
    }
    private void setJoy(float x,float y){joyX=clamp((x-92)/58,-1,1);joyY=clamp((y-(sh-76))/58,-1,1);}

    private void render(){
        if(!holder.getSurface().isValid())return;Canvas c=holder.lockCanvas();if(c==null)return;
        sw=c.getWidth();sh=c.getHeight();c.drawColor(0xff344b3c);
        c.save();float ox=shake>0?(random.nextFloat()-.5f)*shake:0,oy=shake>0?(random.nextFloat()-.5f)*shake:0;
        c.translate(-camX+ox,-camY+oy);drawCity(c);drawCars(c);drawCops(c);drawParticles(c);drawPlayer(c);c.restore();drawHud(c);
        if(paused)drawPause(c);
        holder.unlockCanvasAndPost(c);
    }
    private void drawCity(Canvas c){
        p.setColor(0xff435148);c.drawRect(0,0,WORLD,WORLD,p);
        for(int i=0;i<=WORLD;i+=BLOCK){
            p.setColor(0xff77776c);c.drawRect(i-202,0,i+202,WORLD,p);c.drawRect(0,i-202,WORLD,i+202,p);
            p.setColor(0xff363b40);c.drawRect(i-185,0,i+185,WORLD,p);c.drawRect(0,i-185,WORLD,i+185,p);
            p.setColor(0xffd8c989);p.setStrokeWidth(3);
            for(int n=0;n<WORLD;n+=76){c.drawLine(i-5,n,i-5,n+28,p);c.drawLine(n,i-5,n+28,i-5,p);}
        }
        p.setColor(0xff287d94);c.drawRect(3000,0,3180,WORLD,p);
        p.setColor(0xff5a8b58);c.drawRoundRect(85,2250,445,2670,30,30,p);
        for(int n=0;n<12;n++){p.setColor(0xff356d46);c.drawCircle(115+(n%4)*85,2290+(n/4)*115,22,p);}
        for(Building b:buildings){
            p.setColor(0x55000000);c.drawRoundRect(b.x+17,b.y+20,b.x+b.w+17,b.y+b.h+20,12,12,p);
            p.setColor(0xff292e33);c.drawRoundRect(b.x-9,b.y-9,b.x+b.w+9,b.y+b.h+9,5,5,p);
            p.setColor(b.color);c.drawRect(b.x,b.y,b.x+b.w,b.y+b.h,p);
            p.setColor(adjust(b.color,1.22f));Path roof=new Path();roof.moveTo(b.x,b.y);roof.lineTo(b.x+18,b.y-20);roof.lineTo(b.x+b.w+18,b.y-20);roof.lineTo(b.x+b.w,b.y);roof.close();c.drawPath(roof,p);
            p.setColor(0xff3e474b);c.drawRect(b.x+18,b.y+26,b.x+b.w-18,b.y+33,p);
            p.setColor(0xffc3d3d1);for(int a=0;a<3;a++)for(int d=0;d<2;d++)c.drawRoundRect(b.x+24+a*58,b.y+54+d*62,b.x+47+a*58,b.y+77+d*62,3,3,p);
            p.setColor(0xfff2d58a);p.setTextSize(11);c.drawText(b.sign,b.x+15,b.y+b.h-15,p);
        }
        float mx=jobStage==1&&jobType!=0?targetX:2600,my=jobStage==1&&jobType!=0?targetY:2600;p.setColor(0x5539f2a2);c.drawCircle(mx,my,58+(float)Math.sin(System.currentTimeMillis()/180.0)*8,p);
        p.setColor(0xff4affae);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);c.drawCircle(mx,my,26,p);p.setStyle(Paint.Style.FILL);
    }
    private int adjust(int color,float factor){return Color.rgb(Math.min(255,(int)(Color.red(color)*factor)),Math.min(255,(int)(Color.green(color)*factor)),Math.min(255,(int)(Color.blue(color)*factor)));}
    private void drawCars(Canvas c){for(Car v:cars){c.save();c.translate(v.x,v.y);c.rotate((float)Math.toDegrees(v.a));p.setColor(0x77000000);c.drawRoundRect(-27,-15,29,17,8,8,p);p.setColor(v.color);c.drawRoundRect(-26,-15,26,15,7,7,p);p.setColor(0xffa9c5ca);c.drawRoundRect(-8,-11,13,11,4,4,p);p.setColor(0xff22272c);c.drawRect(-19,-18,-7,-13,p);c.drawRect(11,-18,21,-13,p);c.drawRect(-19,13,-7,18,p);c.drawRect(11,13,21,18,p);if(v.occupied){p.setColor(0xffffe074);c.drawRect(20,-8,24,8,p);}c.restore();}}
    private void drawCops(Canvas c){for(Cop cop:cops){c.save();c.translate(cop.x,cop.y);c.rotate((float)Math.toDegrees(cop.a));p.setColor(0xff315e9a);c.drawRoundRect(-25,-15,25,15,7,7,p);p.setColor(0xffe7e9df);c.drawRect(-8,-11,8,11,p);p.setColor(cop.stun>0?0xff777777:0xffff4c54);c.drawRect(-4,-19,5,-15,p);c.restore();}}
    private void drawPlayer(Canvas c){if(inCar)return;c.save();c.translate(px,py);c.rotate((float)Math.toDegrees(angle));p.setColor(0x66000000);c.drawOval(-14,-7,17,12,p);p.setColor(0xffefbd91);c.drawCircle(0,0,10,p);p.setColor(0xff253247);c.drawRoundRect(-9,7,9,19,4,4,p);p.setColor(0xffffdc78);c.drawCircle(13,0,3,p);c.restore();}
    private void drawParticles(Canvas c){for(Particle q:particles){p.setColor(q.color);p.setAlpha((int)(255*q.life));c.drawCircle(q.x,q.y,3+5*(1-q.life),p);}p.setAlpha(255);}
    private void drawHud(Canvas c){
        float w=c.getWidth(),h=c.getHeight();
        p.setColor(0xdd101820);c.drawRoundRect(14,14,258,112,16,16,p);
        p.setColor(0xfff7f1df);p.setTextSize(24);c.drawText("$ "+(int)cash,30,45,p);
        p.setColor(0xff34404a);c.drawRoundRect(30,58,232,73,8,8,p);p.setColor(0xff43d895);c.drawRoundRect(30,58,30+202*health/100,73,8,8,p);
        p.setColor(0xffaebcc1);p.setTextSize(14);c.drawText("HEALTH",30,96,p);
        if(inCar){Car car=playerCar();p.setColor(0xffffd56a);c.drawText("CAR  "+(int)Math.abs(car==null?0:car.speed)+" KM/H",105,96,p);}
        p.setTextSize(25);for(int i=0;i<5;i++){p.setColor(i<wanted?0xffffd34c:0xff59616a);c.drawText("★",w-177+i*29,42,p);}
        p.setColor(0xdd101820);c.drawCircle(w-86,123,63,p);p.setColor(0xffe6e1cf);c.drawRoundRect(w-127,14,w-55,48,8,8,p);p.setColor(0xff28323a);p.setTextSize(14);c.drawText(paused?"PLAY":"PAUSE",w-118,36,p);p.setColor(0xff667477);c.drawCircle(w-86,123,52,p);
        p.setColor(0xff323a40);c.drawRect(w-91,74,w-81,172,p);c.drawRect(w-132,118,w-40,128,p);
        p.setColor(0xff53e29b);c.drawCircle(w-86+(px/ WORLD-.5f)*90,123+(py/WORLD-.5f)*90,5,p);
        p.setColor(0xdd101820);c.drawRoundRect(16,h-126,178,h-16,18,18,p);
        p.setColor(0xffd8e9df);p.setTextSize(14);c.drawText("MOVE",66,h-103,p);p.setColor(0x667f9299);c.drawCircle(96,h-68,37,p);
        p.setColor(0xffbde8d2);c.drawCircle(96+joyX*25,h-68+joyY*25,12,p);
        button(c,w-242,h-104,inCar?"EXIT":"ENTER");button(c,w-137,h-104,"ACTION");
        button(c,w-242,h-27,"SWAP");if(inCar)button(c,w-350,h-104,"GAS");if(inCar)button(c,w-350,h-27,"DRIFT");
        p.setColor(0xffbde8d2);p.setTextSize(13);c.drawText("GADGET "+(weapon+1),w-242,h-139,p);
        if(jobStage==1){
            p.setColor(0xdd101820);c.drawRoundRect(w/2-210,16,w/2+210,57,12,12,p);p.setColor(0xff55e9a1);p.setTextSize(15);
            String title=jobType==0?"GETAWAY  •  LOSE THE PATROL":jobType==1?"COURIER  •  "+targetName:"HOT DELIVERY  •  "+targetName;
            c.drawText(title+"  •  $"+jobReward,w/2-190,43,p);
        }else{p.setColor(0xffd8e9df);p.setTextSize(13);c.drawText("JOBS COMPLETED "+completedJobs+"  •  TAP JOB",w/2-100,h-19,p);}
        if(System.currentTimeMillis()<toastUntil){p.setColor(0xe6111820);c.drawRoundRect(w/2-220,68,w/2+220,112,12,12,p);p.setColor(0xfff8f1dd);p.setTextSize(17);c.drawText(toast,w/2-200,96,p);}
    }
    private void button(Canvas c,float x,float y,String label){p.setColor(0xd91b2830);c.drawRoundRect(x,y,x+88,y+62,14,14,p);p.setColor(0xfff7f1df);p.setTextSize(13);c.drawText(label,x+10,y+36,p);}
    private void drawPause(Canvas c){p.setColor(0x99081118);c.drawRect(0,0,sw,sh,p);p.setColor(0xfff5efdc);p.setTextSize(42);c.drawText("PAUSED",sw/2f-88,sh/2f,p);p.setTextSize(18);c.drawText("Tap the top right corner to continue",sw/2f-155,sh/2f+38,p);}
}

package com.topdowncity.game;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLUtils;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Random;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Stylized low-poly 3D city rendered entirely with OpenGL ES 2.0. */
public final class City3DView extends GLSurfaceView implements GLSurfaceView.Renderer {
    private static final String VS="attribute vec3 aPos; attribute vec4 aColor; attribute vec2 aUv; uniform mat4 uMvp; varying vec4 vColor; varying vec2 vUv; void main(){gl_Position=uMvp*vec4(aPos,1.0);vColor=aColor;vUv=aUv;}";
    private static final String FS="precision mediump float; varying vec4 vColor; varying vec2 vUv; uniform sampler2D uTex; uniform float uUseTex; void main(){vec4 t=texture2D(uTex,vUv);gl_FragColor=mix(vColor,t*vColor,uUseTex);}";
    private final float[] projection=new float[16], view=new float[16], vp=new float[16], model=new float[16], mvp=new float[16];
    private final Random random=new Random(99);
    private FloatBuffer cityBuffer; private final HashMap<Integer,FloatBuffer> cubeCache=new HashMap<>();
    private int cityCount, program, posLoc,colorLoc,uvLoc,mvpLoc,texLoc,useTexLoc,textureId;
    private float px=0,pz=0,heading=0,joyX,joyY,velocity=0,camX,camY,camZ;
    private float health=100,cash=250,wanted=0;
    private volatile boolean driving,gas,actionHeld;
    private int job=0,jobTime=0,completed=0,jobType=0,jobLeg=0;
    private float targetX=18,targetZ=18;
    private final ArrayList<Car> cars=new ArrayList<>(); private final ArrayList<Building> cityBuildings=new ArrayList<>();
    private final ArrayList<Cop> cops=new ArrayList<>();
    private long last=System.nanoTime();
    private static final class Car {float x,z,a,speed;int color;boolean traffic,occupied;Car(float x,float z,float a,float speed,int color,boolean traffic){this.x=x;this.z=z;this.a=a;this.speed=speed;this.color=color;this.traffic=traffic;}}
    private static final class Cop {float x,z,a;Cop(float x,float z){this.x=x;this.z=z;}}\n    private static final class Building {float x,z,rx,rz;Building(float x,float z,float rx,float rz){this.x=x;this.z=z;this.rx=rx;this.rz=rz;}}
    public City3DView(Context c){super(c);setEGLContextClientVersion(2);setRenderer(this);setRenderMode(RENDERMODE_CONTINUOUSLY);setFocusable(true);seedCars();load();}
    private void load(){android.content.SharedPreferences s=getContext().getSharedPreferences("eastside_save",Context.MODE_PRIVATE);cash=s.getInt("cash",250);completed=s.getInt("jobs",0);}
    public int cash(){return (int)cash;} public int health(){return (int)health;} public int jobs(){return completed;} public float wanted(){return wanted;} public boolean isDriving(){return driving;} public String jobTitle(){if(job==0)return "JOB BOARD";return jobType==0?"GETAWAY • LOSE THE PATROL":jobType==1?"COURIER • EAST DOCKS":jobLeg==0?"HOT DELIVERY • PICKUP":"HOT DELIVERY • NORTH GARAGE";} public int jobSeconds(){return job==0?0:Math.max(0,120-jobTime/60);}
    public void save(){getContext().getSharedPreferences("eastside_save",Context.MODE_PRIVATE).edit().putInt("cash",(int)cash).putInt("jobs",completed).apply();}
    private void seedCars(){int[] cs={0xffe56952,0xff4e9bc0,0xffdfb753,0xffe8e5d8,0xff9f6bad,0xff57a782};for(int i=0;i<20;i++){float row=(i%5)*12-24;float col=(i/5)*12-24;boolean horizontal=i%2==0;cars.add(horizontal?new Car(row,col+.9f,1.5708f,18+(i%4)*5,cs[i%cs.length],true):new Car(col+.9f,row,0,18+(i%4)*5,cs[i%cs.length],true));}}
    @Override public void onSurfaceCreated(GL10 gl,EGLConfig cfg){
        GLES20.glClearColor(.025f,.045f,.08f,1);GLES20.glEnable(GLES20.GL_DEPTH_TEST);GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        program=link(VS,FS);posLoc=GLES20.glGetAttribLocation(program,"aPos");colorLoc=GLES20.glGetAttribLocation(program,"aColor");uvLoc=GLES20.glGetAttribLocation(program,"aUv");mvpLoc=GLES20.glGetUniformLocation(program,"uMvp");texLoc=GLES20.glGetUniformLocation(program,"uTex");useTexLoc=GLES20.glGetUniformLocation(program,"uUseTex");loadTexture();
        cityBuffer=buffer(buildCity());cityCount=cityBuffer.capacity()/9;
    }
    @Override public void onSurfaceChanged(GL10 gl,int w,int h){GLES20.glViewport(0,0,w,h);Matrix.perspectiveM(projection,0,48f,(float)w/Math.max(1,h),.1f,180f);}
    @Override public void onDrawFrame(GL10 gl){
        long now=System.nanoTime();float dt=Math.min(.05f,(now-last)/1e9f);last=now;update(dt);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);GLES20.glUseProgram(program);
        float follow=driving?10f:8f, up=driving?8f:7f;
        camX=px-(float)Math.sin(heading)*follow;camY=up;camZ=pz-(float)Math.cos(heading)*follow;
        Matrix.setLookAtM(view,0,camX,camY,camZ,px,0,pz,0,1,0);Matrix.multiplyMM(vp,0,projection,0,view,0);
        drawStatic();
        for(Car car:cars)drawCar(car.x,.18f,car.z,car.a,car.color,car==playerCar());
        for(Cop cop:cops)drawCar(cop.x,.2f,cop.z,cop.a,0xff2672c2,false);
        if(job==1&&jobType!=0)drawMarker();
        if(!driving)drawPerson(px,.08f,pz,heading);
    }
    private void update(float dt){
        float forward=-joyY,turn=joyX;
        if(driving){
            if(gas)velocity+=24*dt;else velocity*=.97f;
            velocity=Math.max(-7,Math.min(26,velocity));heading+=turn*dt*(.5f+Math.abs(velocity)*.07f);
            float nx=px+(float)Math.sin(heading)*velocity*dt,nz=pz+(float)Math.cos(heading)*velocity*dt;if(!blocked(nx,nz)){px=nx;pz=nz;}else{velocity*=-.28f;health=Math.max(0,health-.3f);}
        }else{
            float speed=8f;float nx=px+turn*speed*dt,nz=pz-forward*speed*dt;if(!blocked(nx,nz)){px=nx;pz=nz;}else if(!blocked(nx,pz))px=nx;else if(!blocked(px,nz))pz=nz;
            if(Math.abs(turn)+Math.abs(forward)>.15f)heading=(float)Math.atan2(turn,-forward);
        }
        px=Math.max(-29,Math.min(29,px));pz=Math.max(-29,Math.min(29,pz));
        for(Car c:cars)if(c.traffic&&!c.occupied){c.x+=Math.sin(c.a)*c.speed*dt*.08f;c.z+=Math.cos(c.a)*c.speed*dt*.08f;if(c.x>30)c.x=-30;if(c.x<-30)c.x=30;if(c.z>30)c.z=-30;if(c.z<-30)c.z=30;}
        if(wanted>=1&&cops.isEmpty()){for(int i=0;i<Math.min(4,(int)wanted+1);i++)cops.add(new Cop(px+(i-2)*11,pz-20-i*3));}
        for(Cop c:cops){c.a=(float)Math.atan2(px-c.x,pz-c.z);c.x+=Math.sin(c.a)*dt*2.3f;c.z+=Math.cos(c.a)*dt*2.3f;if(Math.hypot(c.x-px,c.z-pz)<1.2f){health-=dt*5;if(health<=0){health=100;cash=Math.max(0,cash-100);wanted=0;cops.clear();px=0;pz=0;driving=false;break;}}}
        if(job==1){
            jobTime++;
            if(jobType==0){if(cops.isEmpty()||Math.hypot(cops.get(0).x-px,cops.get(0).z-pz)>22)wanted=Math.max(0,wanted-dt*.2f);if(wanted<.15f&&jobTime>100)completeJob();}
            else if(Math.hypot(targetX-px,targetZ-pz)<2.1f){if(jobType==2&&jobLeg==0){jobLeg=1;targetX=18;targetZ=-18;}else completeJob();}
            if(jobTime>7200){job=0;}
        }
        if(actionHeld&&!driving){wanted=Math.min(5,wanted+dt*.2f);for(Cop c:cops)if(Math.hypot(c.x-px,c.z-pz)<5){c.x+=Math.sin(heading)*2;c.z+=Math.cos(heading)*2;}}
    }
    private boolean blocked(float x,float z){if(x<-30||x>30||z<-30||z>30)return true;for(Building b:cityBuildings)if(Math.abs(x-b.x)<b.rx&&Math.abs(z-b.z)<b.rz)return true;return false;}\n    public void setJoy(float x,float y){joyX=Math.max(-1,Math.min(1,x));joyY=Math.max(-1,Math.min(1,y));}
    public void setGas(boolean b){gas=b;}
    public void action(){if(driving){driving=false;Car c=playerCar();if(c!=null)c.occupied=false;}else{Car near=null;float d=3.2f;for(Car c:cars){float v=(float)Math.hypot(c.x-px,c.z-pz);if(v<d){d=v;near=c;}}if(near!=null){near.occupied=true;near.traffic=false;driving=true;heading=near.a;}else actionHeld=!actionHeld;}}
    public void startJob(){if(job!=0)return;job=1;jobTime=0;jobLeg=0;jobType=completed%3;if(jobType==0){wanted=Math.max(1,wanted);targetX=0;targetZ=0;}else if(jobType==1){targetX=18;targetZ=18;}else{targetX=-17;targetZ=20;}}
    private void completeJob(){cash+=jobType==0?500:jobType==1?350:650;completed++;job=0;save();}
    private Car playerCar(){for(Car c:cars)if(c.occupied)return c;return null;}
    private void drawStatic(){Matrix.setIdentityM(model,0);Matrix.multiplyMM(mvp,0,vp,0,model,0);GLES20.glUniformMatrix4fv(mvpLoc,1,false,mvp,0);GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);cityBuffer.position(0);GLES20.glEnableVertexAttribArray(posLoc);GLES20.glEnableVertexAttribArray(colorLoc);GLES20.glEnableVertexAttribArray(uvLoc);GLES20.glVertexAttribPointer(posLoc,3,GLES20.GL_FLOAT,false,36,cityBuffer);cityBuffer.position(3);GLES20.glVertexAttribPointer(colorLoc,4,GLES20.GL_FLOAT,false,36,cityBuffer);cityBuffer.position(7);GLES20.glVertexAttribPointer(uvLoc,2,GLES20.GL_FLOAT,false,36,cityBuffer);cityBuffer.position(0);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,textureId);GLES20.glUniform1i(texLoc,0);GLES20.glUniform1f(useTexLoc,1f);GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,cityCount);}
    private void drawMarker(){
        float pulse=.55f+(float)Math.sin(System.nanoTime()/180000000.0)*.12f;
        drawCube(targetX,.18f,targetZ,0,1.4f,.12f,1.4f,0xffdcb950);
        drawCube(targetX,.75f+pulse,targetZ,0,.22f,1.25f,.22f,0xffffd56c);
        drawCube(targetX,.5f+pulse*1.65f,targetZ,0,.62f,.18f,.62f,0xffffeaa3);
        for(int i=0;i<4;i++){float a=i*1.5708f;drawCube(targetX+(float)Math.cos(a)*1.05f,.22f,targetZ+(float)Math.sin(a)*1.05f,0,.34f,.1f,.34f,0xff42e5a1);}
    }
    private void drawCar(float x,float y,float z,float a,int color,boolean player){
        drawCube(x,y,z,a,1.28f,.62f,2.18f,color);
        drawCube(x+(float)Math.sin(a)*.12f,y+.49f,z+(float)Math.cos(a)*.12f,a,.98f,.48f,1.14f,player?0xff69b8c3:0xff7799a5);
        for(int side=-1;side<=1;side+=2)for(int end=-1;end<=1;end+=2){
            float lx=side*.69f,lz=end*.68f;
            float wx=x+(float)Math.cos(a)*lx+(float)Math.sin(a)*lz;
            float wz=z-(float)Math.sin(a)*lx+(float)Math.cos(a)*lz;
            drawCube(wx,y-.12f,wz,a,.22f,.34f,.38f,0xff171c20);
        }
        for(int side=-1;side<=1;side+=2){
            float lx=side*.42f;
            float fx=x+(float)Math.cos(a)*lx+(float)Math.sin(a)*.99f;
            float fz=z-(float)Math.sin(a)*lx+(float)Math.cos(a)*.99f;
            drawCube(fx,y+.04f,fz,a,.26f,.14f,.11f,0xffffe3a0);
            float tx=x+(float)Math.cos(a)*lx-(float)Math.sin(a)*.99f;
            float tz=z-(float)Math.sin(a)*lx-(float)Math.cos(a)*.99f;
            drawCube(tx,y+.04f,tz,a,.25f,.13f,.1f,0xffdf5048);
        }
        if(player)drawCube(x,y+.28f,z,a,.13f,.08f,1.5f,0xffffd46e);
    }
    private void drawPerson(float x,float y,float z,float a){
        drawCube(x,y+.55f,z,a,.42f,.62f,.32f,0xff263d5b);
        drawCube(x,y+1.02f,z,a,.32f,.34f,.32f,0xffe7b98d);
        drawCube(x-.14f,y+.16f,z,a,.16f,.36f,.2f,0xff202b3b);
        drawCube(x+.14f,y+.16f,z,a,.16f,.36f,.2f,0xff202b3b);
        drawCube(x-.3f,y+.54f,z,a,.15f,.48f,.18f,0xff263d5b);
        drawCube(x+.3f,y+.54f,z,a,.15f,.48f,.18f,0xff263d5b);
    }
    private void drawCube(float x,float y,float z,float a,float sx,float sy,float sz,int color){
        FloatBuffer b=cubeCache.get(color);if(b==null){b=buffer(buildCube(color));cubeCache.put(color,b);}Matrix.setIdentityM(model,0);Matrix.translateM(model,0,x,y,z);Matrix.rotateM(model,0,(float)Math.toDegrees(a),0,1,0);Matrix.scaleM(model,0,sx,sy,sz);Matrix.multiplyMM(mvp,0,vp,0,model,0);GLES20.glUniformMatrix4fv(mvpLoc,1,false,mvp,0);GLES20.glUniform1f(useTexLoc,0f);GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);GLES20.glEnableVertexAttribArray(posLoc);GLES20.glEnableVertexAttribArray(colorLoc);GLES20.glEnableVertexAttribArray(uvLoc);GLES20.glVertexAttribPointer(posLoc,3,GLES20.GL_FLOAT,false,36,b);b.position(3);GLES20.glVertexAttribPointer(colorLoc,4,GLES20.GL_FLOAT,false,36,b);b.position(7);GLES20.glVertexAttribPointer(uvLoc,2,GLES20.GL_FLOAT,false,36,b);b.position(0);GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,36);
    }
    private void loadTexture(){try{Bitmap bm=BitmapFactory.decodeStream(getContext().getAssets().open("city_atlas.jpg"));int[] ids=new int[1];GLES20.glGenTextures(1,ids,0);textureId=ids[0];GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,textureId);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,bm,0);bm.recycle();}catch(Exception e){textureId=0;}}
    private float[] buildCity(){
        ArrayList<Float> v=new ArrayList<>();box(v,-32,-.2f,-32,64,.25f,64,0xff3d5547);
        for(int n=-3;n<=3;n++){
            box(v,n*12,-.04f,-32,4.4f,.12f,64,0xff30383f);box(v,-32,-.04f,n*12,64,.12f,4.4f,0xff30383f);
            box(v,n*12,-.01f,-32,.09f,.04f,64,0xffd7c77f);box(v,-32,-.01f,n*12,64,.04f,.09f,0xffd7c77f);
            for(int d=-28;d<30;d+=4){box(v,n*12+.9f,.01f,d,.13f,.035f,1.5f,0xffded5ae);box(v,d,.01f,n*12+.9f,1.5f,.035f,.13f,0xffded5ae);}
        }
        int[] colors={0xff9d8069,0xff657e78,0xffb39b67,0xff887a9b,0xff63778e,0xffa87969,0xffb1a58c};
        for(int bx=-3;bx<3;bx++)for(int bz=-3;bz<3;bz++)for(int ix=0;ix<2;ix++)for(int iz=0;iz<2;iz++){
            float x=bx*12+3.5f+ix*4.8f,z=bz*12+3.5f+iz*4.8f,h=1.5f+random.nextFloat()*4.4f,w=2.7f+random.nextFloat()*.6f,d=2.7f+random.nextFloat()*.6f;int col=colors[random.nextInt(colors.length)];
            cityBuildings.add(new Building(x,z,w/2f+.15f,d/2f+.15f));box(v,x,.14f,z,w,.18f,d,0xff242d32);box(v,x,.26f+h/2,z,w,h,d,col);
            box(v,x,.29f+h,z,w+.1f,.12f,d+.1f,shade(col,1.24f));
            for(int row=0;row<Math.max(1,(int)(h/.75f));row++)for(int wi=0;wi<2;wi++){
                float wy=.65f+row*.66f;if(wy>h+.12f)continue;float wx=x+(wi==0?-.63f:.63f);
                box(v,wx,wy,z-d/2-.025f,.38f,.3f,.06f,0xffe8d99c);
                box(v,x-w/2-.025f,wy,z+(wi==0?-.62f:.62f),.06f,.3f,.38f,0xffa9c7cd);
            }
        }
        // A small green square and trees break up the downtown grid.
        box(v,14,.03f,14,6,.12f,6,0xff51845c);
        for(int i=0;i<7;i++){float x=12+(i%3)*2,z=12+(i/3)*2;box(v,x,.45f,z,.22f,.9f,.22f,0xff72533d);box(v,x,1.25f,z,1.25f,1.5f,1.25f,0xff347b51);}
        // warm street lamps on the avenues
        for(int n=-2;n<=2;n++)for(int d=-24;d<=24;d+=12){box(v,n*12+2.2f,.8f,d,.09f,1.6f,.09f,0xff59645d);box(v,n*12+2.2f,1.65f,d,.38f,.12f,.38f,0xffffd787);}
        float[] out=new float[v.size()];for(int i=0;i<v.size();i++)out[i]=v.get(i);return out;
    }
    private float[] buildCube(int color){ArrayList<Float> v=new ArrayList<>();box(v,0,0,0,1,1,1,color);float[] o=new float[v.size()];for(int i=0;i<v.size();i++)o[i]=v.get(i);return o;}
    private void box(ArrayList<Float> out,float x,float y,float z,float w,float h,float d,int c){
        float x0=x-w/2,x1=x+w/2,y0=y-h/2,y1=y+h/2,z0=z-d/2,z1=z+d/2;int tile=tileFor(c);
        float u0=(tile%4)*.25f,u1=u0+.25f,v0=(tile/4)*.25f,v1=v0+.25f;
        face(out,x0,y0,z1,x1,y0,z1,x1,y1,z1,x0,y1,z1,c,u0,v0,u1,v1);
        face(out,x1,y0,z0,x0,y0,z0,x0,y1,z0,x1,y1,z0,shade(c,.76f),u0,v0,u1,v1);
        face(out,x0,y0,z0,x0,y0,z1,x0,y1,z1,x0,y1,z0,shade(c,.86f),u0,v0,u1,v1);
        face(out,x1,y0,z1,x1,y0,z0,x1,y1,z0,x1,y1,z1,shade(c,.68f),u0,v0,u1,v1);
        face(out,x0,y1,z1,x1,y1,z1,x1,y1,z0,x0,y1,z0,shade(c,1.16f),u0,v0,u1,v1);
        face(out,x0,y0,z0,x1,y0,z0,x1,y0,z1,x0,y0,z1,shade(c,.56f),u0,v0,u1,v1);
    }
    private int tileFor(int c){if(c==0xff3d5547||c==0xff51845c||c==0xff347b51)return 11;if(c==0xff30383f)return 8;if(c==0xffd7c77f||c==0xffded5ae)return 10;if(c==0xffe8d99c)return 6;int[] palette={0xff9d8069,0xffa87969,0xffb39b67,0xff657e78,0xff63778e,0xff887a9b,0xffb1a58c};int best=7,dist=999999;for(int i=0;i<palette.length;i++){int dr=android.graphics.Color.red(c)-android.graphics.Color.red(palette[i]),dg=android.graphics.Color.green(c)-android.graphics.Color.green(palette[i]),db=android.graphics.Color.blue(c)-android.graphics.Color.blue(palette[i]);int score=dr*dr+dg*dg+db*db;if(score<dist){dist=score;best=i;}}return dist<13000?best:7;}
    private void face(ArrayList<Float>a,float ax,float ay,float az,float bx,float by,float bz,float cx,float cy,float cz,float dx,float dy,float dz,int color,float u0,float v0,float u1,float v1){vertex(a,ax,ay,az,color,u0,v0);vertex(a,bx,by,bz,color,u1,v0);vertex(a,cx,cy,cz,color,u1,v1);vertex(a,ax,ay,az,color,u0,v0);vertex(a,cx,cy,cz,color,u1,v1);vertex(a,dx,dy,dz,color,u0,v1);}
    private void vertex(ArrayList<Float>a,float x,float y,float z,int c,float u,float v){a.add(x);a.add(y);a.add(z);a.add(((c>>16)&255)/255f);a.add(((c>>8)&255)/255f);a.add((c&255)/255f);a.add(((c>>>24)&255)/255f);a.add(u);a.add(v);}
    private int shade(int color,float f){return android.graphics.Color.rgb(Math.min(255,(int)(android.graphics.Color.red(color)*f)),Math.min(255,(int)(android.graphics.Color.green(color)*f)),Math.min(255,(int)(android.graphics.Color.blue(color)*f)));}
    private FloatBuffer buffer(float[] a){FloatBuffer b=ByteBuffer.allocateDirect(a.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();b.put(a).position(0);return b;}
    private int compile(int type,String src){int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,src);GLES20.glCompileShader(s);return s;}
    private int link(String vs,String fs){int v=compile(GLES20.GL_VERTEX_SHADER,vs),f=compile(GLES20.GL_FRAGMENT_SHADER,fs),p=GLES20.glCreateProgram();GLES20.glAttachShader(p,v);GLES20.glAttachShader(p,f);GLES20.glLinkProgram(p);return p;}
}
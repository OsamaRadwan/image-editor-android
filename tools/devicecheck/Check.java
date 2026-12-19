package com.osama.stillframe.devicecheck;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/** On-device probe for an otherwise unmodified, locally signed evaluation app. */
public final class Check extends Instrumentation {
    private static final String PKG="com.osama.stillframe.preview";
    Bundle args;
    Context ctx;
    Activity activity;
    UiAutomation ui;
    String name,id,tag;
    File root,dir,journal;
    JSONObject project;
    void out(String line) {
        Bundle b=new Bundle(); b.putString("stream",line+"\n"); sendStatus(1,b);
    }
    static void require(boolean condition,String msg) {
        if(!condition) throw new AssertionError(msg);
    }
    static long now() {return SystemClock.elapsedRealtime();}
    static void pause(int n) {SystemClock.sleep(n);}
    static String digest(InputStream input) throws Exception {
        MessageDigest d=MessageDigest.getInstance("SHA-256");
        byte[] buf=new byte[65536];
        try(InputStream in=input){int n;while((n=in.read(buf))!=-1)d.update(buf,0,n);}
        StringBuilder s=new StringBuilder();
        for (byte b:d.digest()) s.append(String.format(Locale.US,"%02x",b&255));
        return s.toString();
    }
    @Override public void onCreate(Bundle params) { super.onCreate(params); args=params; start(); }
    @Override public void onStart() {
        int result=Activity.RESULT_CANCELED;
        Bundle report=new Bundle();
        try {
            ctx=getTargetContext();
            require(PKG.equals(ctx.getPackageName()),"Wrong target");
            tag=args.getString("image","12");
            require(tag.equals("12")||tag.equals("48"),"Unsupported fixture");
            id="58fa5ebd-5011-44a0-bc77-3b8878392f"+tag;
            name="StillframeQA71c"+tag;
            root=new File(ctx.getNoBackupFilesDir(),"projects");
            dir=new File(root,id);
            journal=new File(ctx.getNoBackupFilesDir(),"exports/"+id+".json");
            try(InputStream in=getContext().getAssets().open(tag+".json")) {
                ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] data=new byte[8192];int n;
                while((n=in.read(data))!=-1)b.write(data,0,n);
                project=new JSONObject(b.toString("UTF-8"));
            }
            require(project.getString("id").equals(id)&&name.equals(project.getString("name")),"Unexpected project");
            String mode=args.getString("mode","inspect");
            if(mode.equals("seed")){
                require(!dir.exists()&&!journal.exists(),"Test fixture exists");
                require(dir.mkdirs(),"Unable to create test directory");
                try(InputStream in=getContext().getAssets().open(tag+".jpg")){
                    Files.copy(in,new File(dir,"source.bin").toPath());
                }
                Files.write(new File(dir,"project.json").toPath(),project.toString().getBytes("UTF-8"));
                Files.write(new File(dir,".test-marker").toPath(),id.getBytes("UTF-8"));
            }
            require(dir.isDirectory() && id.equals(read(new File(dir,".test-marker"))),"Missing test marker");
            require(digest(new FileInputStream(new File(dir,"source.bin"))).equals(project.getJSONObject("source").getString("fingerprint")),"Unexpected source");
            JSONObject doc=new JSONObject(read(new File(dir,"project.json")));
            require(id.equals(doc.getString("id"))&&name.equals(doc.getString("name")),"Not the test draft");
            if(mode.equals("clean")){
                require(!journal.exists(),"Unacknowledged save must be resolved first");
                for(File f:dir.listFiles()){
                    require(Arrays.asList("source.bin","project.json","previous.json",".test-marker").contains(f.getName())&&f.isFile(),"Unexpected test file");
                }
                for(File f:dir.listFiles())Files.delete(f.toPath());
                Files.delete(dir.toPath());
                Files.deleteIfExists(new File(ctx.getCacheDir(),"thumbnails/"+id+".png").toPath());
            } else if (!mode.equals("seed")&&!mode.equals("inspect")){
                ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
                Intent startIntent=new Intent(Intent.ACTION_MAIN).setClassName(PKG,"com.osama.stillframe.MainActivity")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity=startActivitySync(startIntent);
                waitForIdleSync();
                if(mode.equals("screens")) {
                    File[] projects=root.listFiles(File::isDirectory);
                    require(projects!=null&&projects.length==2,"Use only the two test drafts");
                    for(File folder:projects) {
                        require(folder.getName().startsWith("58fa5ebd-5011-44a0-bc77-3b8878392f")&&
                            folder.getName().equals(read(new File(folder,".test-marker"))),"Not a fixture");
                        JSONObject data=new JSONObject(read(new File(folder,"project.json")));
                        require(data.getString("name").equals("StillframeQA71c"+folder.getName().substring(34))&&
                            data.getLong("revision")<=2,"Unexpected draft");
                    }
                    waitFor(name,5000);pause(650);
                    evidence("home");
                }
                click(name);
                waitFor("Draft saved",8000);
                pause(550);
                test(mode);
            } else {
                out("fixture="+tag+" revision="+doc.getLong("revision")+" objects="+doc.getJSONObject("recipe").getJSONArray("objects").length());
            }
            result=Activity.RESULT_OK; report.putString("stream","OK "+mode+"\n");
        }catch(Throwable t){
            StringWriter log=new StringWriter();t.printStackTrace(new PrintWriter(log));report.putString("stream","ERROR "+log+"\n");
        }finally{finish(result,report);}
    }
    static String read(File file) throws IOException {return new String(Files.readAllBytes(file.toPath()),"UTF-8");}
    AccessibilityNodeInfo search(AccessibilityNodeInfo node,String text){
        if(node==null || !PKG.contentEquals(String.valueOf(node.getPackageName()))) return null;
        String value=String.valueOf(node.getText());
        String desc=String.valueOf(node.getContentDescription());
        if(node.isVisibleToUser()&&(value.equals(text)||desc.equals(text) ||
          (text.endsWith("*")&&(desc.startsWith(text.substring(0,text.length()-1))||value.startsWith(text.substring(0,text.length()-1)))))) return node;
        for(int i=node.getChildCount()-1;i>=0;i--){
            AccessibilityNodeInfo found=search(node.getChild(i),text);
            if(found!=null)return found;
        }
        return null;
    }
    AccessibilityNodeInfo waitFor(String text,int timeout){
        long end=now()+timeout;
        do{
            AccessibilityNodeInfo found=search(ui.getRootInActiveWindow(),text);
            if (found!=null)return found;
            pause(20);
        }while(now()<end);
        throw new AssertionError("Missing control: "+text);
    }
    void click(String text) {
        AccessibilityNodeInfo n=waitFor(text,6500);
        while(n!=null&&!n.isClickable())n=n.getParent();
        require(n!=null&&n.isEnabled()&&PKG.contentEquals(n.getPackageName())&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK),"Cannot activate "+text);
    }
    private void motionTest(boolean pan) throws Exception {
        click("Zoom in");pause(180);
        click("Zoom in");pause(180);
        click("Zoom in");pause(800);
        Rect box=new Rect();
        waitFor("Image canvas,*",2000).getBoundsInScreen(box);
        require(!box.isEmpty(),"No canvas");
        HandlerThread t=new HandlerThread("FrameReporter");t.start();
        List<long[]> frames=Collections.synchronizedList(new ArrayList<>());
        Window.OnFrameMetricsAvailableListener listener=(w,m,dropped)->{
            frames.add(new long[]{m.getMetric(FrameMetrics.TOTAL_DURATION),m.getMetric(FrameMetrics.DRAW_DURATION),
                m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION),m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP),dropped,
                m.getMetric(FrameMetrics.GPU_DURATION),m.getMetric(FrameMetrics.SYNC_DURATION),
                m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION),m.getMetric(FrameMetrics.ANIMATION_DURATION),
                m.getMetric(FrameMetrics.INPUT_HANDLING_DURATION),m.getMetric(FrameMetrics.DEADLINE),
                m.getMetric(FrameMetrics.VSYNC_TIMESTAMP),m.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION),
                m.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION)});
        };
        Window window=activity.getWindow();
        runOnMainSync(()->window.addOnFrameMetricsAvailableListener(listener,new Handler(t.getLooper())));
        java.util.concurrent.CountDownLatch done=new java.util.concurrent.CountDownLatch(1);
        int steps=240;
        runOnMainSync(()->Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback(){
            int index=0;long start=0;
            final float cx=box.exactCenterX(),cy=box.exactCenterY();
            void emit(int action,float x,float y,float span,int n) {
                if(action==0)start=SystemClock.uptimeMillis();
                MotionEvent.PointerProperties[] props=new MotionEvent.PointerProperties[n];
                MotionEvent.PointerCoords[] pts=new MotionEvent.PointerCoords[n];
                for(int j=0;j<n;j++){
                    props[j]=new MotionEvent.PointerProperties();
                    props[j].id=j;props[j].toolType=MotionEvent.TOOL_TYPE_FINGER;
                    pts[j]=new MotionEvent.PointerCoords();
                    pts[j].pressure=1;pts[j].size=.1f;pts[j].x=x+(j==0?-span:span);pts[j].y=y;
                }
                MotionEvent event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,n,props,pts,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
                activity.dispatchTouchEvent(event);event.recycle();
            }
            @Override public void doFrame(long ns) {
                if(!activity.hasWindowFocus()){done.countDown();return;}
                double a=index*2*Math.PI/steps;
                float x=cx+(float)Math.sin(a*3)*box.width()*.18f;
                float y=cy+(float)Math.sin(a*4)*box.height()*.07f;
                float span=pan?0:box.width()*(.16f+.035f*(float)Math.sin(a*2)+.02f*index/steps);
                if(index==0){
                    emit(MotionEvent.ACTION_DOWN,x,y,span,1);
                    if(!pan)emit(MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),x,y,span,2);
                }else emit(MotionEvent.ACTION_MOVE,x,y,span,pan?1:2);
                if(++index<=steps) Choreographer.getInstance().postFrameCallback(this);
                else {
                    if(!pan)emit(MotionEvent.ACTION_POINTER_UP|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),x,y,span,2);
                    emit(MotionEvent.ACTION_UP,x,y,span,1);done.countDown();
                }
            }
        }));
        require(done.await(14,java.util.concurrent.TimeUnit.SECONDS),"Gesture timeout");
        pause(280);
        runOnMainSync(()->window.removeOnFrameMetricsAvailableListener(listener));
        t.quitSafely();t.join();
        require(frames.size()>100,"Insufficient gesture frames");
        out("refresh="+activity.getWindowManager().getDefaultDisplay().getRefreshRate()+" frames="+frames.size());
        int i=0;
        StringBuilder batch=new StringBuilder();
        for(long[] frame:frames){
            batch.append("FRAME,").append(++i);
            for(long ns:frame)batch.append(",").append(ns);
            batch.append("\n");
        }
        out(batch.toString().trim());
        String state=waitFor("Image canvas,*",2000).getContentDescription().toString();
        out("Result "+state);
        require(state.contains(pan?"Zoom 274%":"Zoom 309%"),"Unexpected gesture result");
        click("Fit");waitFor("100%",1500);
    }
    Bitmap capture(Rect rect) throws Exception {
        final Bitmap b=Bitmap.createBitmap(rect.width(),rect.height(),Bitmap.Config.ARGB_8888);
        java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
        int[] code={-1};
        PixelCopy.request(activity.getWindow(),rect,b,c->{code[0]=c;latch.countDown();},new Handler(Looper.getMainLooper()));
        require(latch.await(2,java.util.concurrent.TimeUnit.SECONDS)&&code[0]==PixelCopy.SUCCESS,"Preview capture unavailable");
        return b;
    }
    Rect photoBounds(){
        Rect rect=new Rect();
        waitFor("Image canvas,*",2500).getBoundsInScreen(rect);
        float inset=12*ctx.getResources().getDisplayMetrics().density;
        float scale=Math.min((rect.width()-2*inset)/4000f,(rect.height()-2*inset)/3000f);
        int w=Math.round(scale*4000),h=Math.round(scale*3000);
        int l=Math.round(rect.exactCenterX()-w*.5f),t=Math.round(rect.exactCenterY()-h*.5f);
        return new Rect(l,t,l+w,t+h);
    }
    int[] pixels(Bitmap b){
        int[] values=new int[b.getWidth()*b.getHeight()];
        b.getPixels(values,0,b.getWidth(),0,0,b.getWidth(),b.getHeight());
        return values;
    }
    void compare(Bitmap screen,Uri uri) throws Exception {
        Bitmap full;
        try(InputStream in=ctx.getContentResolver().openInputStream(uri)) {full=BitmapFactory.decodeStream(in);}
        Bitmap reduced=Bitmap.createScaledBitmap(full,screen.getWidth(),screen.getHeight(),true);
        int[] a=pixels(screen),b=pixels(reduced);
        int[] delta=new int[a.length];
        long sum=0;
        for(int i=0;i<a.length;i++){
            int dr=Math.abs(Color.red(a[i])-Color.red(b[i])),dg=Math.abs(Color.green(a[i])-Color.green(b[i])),
            db=Math.abs(Color.blue(a[i])-Color.blue(b[i]));
            delta[i]=Math.max(dr,Math.max(dg,db));
            sum+=dr+dg+db;
        }
        Arrays.sort(delta);
        out("COMPARE width="+screen.getWidth()+" height="+screen.getHeight()+" meanChannelError="+(sum/(3.0*a.length))+
            " medianMaxError="+delta[delta.length/2]+" p95MaxError="+delta[(int)(.95*delta.length)]);
        for(int i=0;i<2;i++){
            int[] src=i==0?a:b;
            int l=screen.getWidth(),r=-1,t=screen.getHeight(),bt=-1;
            for(int j=0;j<src.length;j++){
                int c=src[j],x=j%screen.getWidth(),y=j/screen.getWidth();
                if(Color.green(c)>200&&Color.blue(c)>200&&Color.red(c)<75){
                    l=Math.min(l,x);r=Math.max(r,x);t=Math.min(t,y);bt=Math.max(bt,y);
                }
            }
            out("ELLIPSE "+(i==0?"screen":"export")+" left="+l+" right="+r+" top="+t+" bottom="+bt);
            require(r>l&&bt>t,"Missing annotation");
        }
        full.recycle();reduced.recycle();screen.recycle();
    }
    long setSlider(float value){
        AccessibilityNodeInfo n=waitFor("Brightness",3000);
        require(n.getRangeInfo()!=null,"Brightness is not a slider");
        Bundle args=new Bundle();
        args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,value);
        long request=now();
        require(n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(),args),"Slider unavailable");
        return request;
    }
    void sliderTest() throws Exception {
        click("Adjust");pause(750);
        Rect box=photoBounds();
        Rect rect=new Rect(box.centerX()-128,box.centerY()-118,box.centerX()+128,box.centerY()+26);
        setSlider(40);pause(480);Bitmap light=capture(rect);
        setSlider(-40);pause(480);Bitmap dark=capture(rect);
        require(!light.sameAs(dark),"Adjustment had no visible effect");
        int count=Integer.parseInt(args.getString("n","1"));
        for(int i=1;i<=count;i++){
            Bitmap before=(i%2==1)?dark:light,after=(i%2==1)?light:dark;
            long lookup=now(),feedback=-1,settled=-1;
            boolean interactive=false;
            int probes=0;
            long start=setSlider(i%2==1?40:-40);
            while(now()-start<1800){
                Bitmap current=capture(rect);
                long dt=now()-start;
                probes++;
                boolean changed=!before.sameAs(current);
                boolean finalPixels=after.sameAs(current);
                current.recycle();
                if(changed && feedback<0)feedback=dt;
                if(changed&&!finalPixels)interactive=true;
                if(finalPixels&&dt>=130){settled=dt;break;}
                pause(10);
            }
            out("SLIDER,"+i+","+feedback+","+settled+","+(interactive?1:0)+","+probes+","+(start-lookup));
            require(feedback>0&&settled>0,"Failed to match final image");
            pause(120);
        }
        click("Cancel");pause(360);
        light.recycle();dark.recycle();
    }
    void openTest() throws Exception {
        int count=Integer.parseInt(args.getString("n","1"));
        Rect rect=photoBounds();
        Rect patch=new Rect(rect.centerX()-120,rect.centerY()-92,rect.centerX()+120,rect.centerY()+48);
        Bitmap expected=capture(patch);
        for (int i=1;i<=count;i++){
            click("Back");waitFor(name,5000);pause(300);
            long start=now();
            click(name);
            waitFor("Draft saved",8000);
            long ready=now()-start;
            boolean matched=false;
            while(now()-start<5000){
                Bitmap current=capture(patch);
                matched=current.sameAs(expected);
                current.recycle();
                if(matched)break;
                pause(15);
            }
            out("OPEN,"+i+","+ready+","+(now()-start));
            require(matched,"Missing rendered preview");
            pause(220);
        }
        expected.recycle();
    }
    void evidence(String type) throws Exception {
        require(activity.hasWindowFocus(),"App window unavailable");
        View decor=activity.getWindow().getDecorView();
        WindowInsets ins=decor.getRootWindowInsets();
        Rect bounds=new Rect(ins.getSystemWindowInsetLeft(),ins.getSystemWindowInsetTop(),
            decor.getWidth()-ins.getSystemWindowInsetRight(),decor.getHeight()-ins.getSystemWindowInsetBottom());
        Bitmap bitmap=capture(bounds);
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        require(bitmap.compress(Bitmap.CompressFormat.PNG,100,data),"Unable to save app capture");
        bitmap.recycle();
        String wire=android.util.Base64.encodeToString(data.toByteArray(),android.util.Base64.NO_WRAP);
        for(int pos=0;pos<wire.length();pos+=3000)
            out("CAPTURE_"+type+"="+wire.substring(pos,Math.min(wire.length(),pos+3000)));
    }
    void holdEvent(long start,int action,int n,float x,float y,float span) {
        runOnMainSync(()->{
            require(activity.hasWindowFocus(),"Lost test window");
            MotionEvent.PointerProperties[] props=new MotionEvent.PointerProperties[n];
            MotionEvent.PointerCoords[] points=new MotionEvent.PointerCoords[n];
            for(int j=0;j<n;j++){
                props[j]=new MotionEvent.PointerProperties();
                props[j].id=j;
                props[j].toolType=MotionEvent.TOOL_TYPE_FINGER;
                points[j]=new MotionEvent.PointerCoords();
                points[j].pressure=1;
                points[j].size=.1f;
                points[j].x=x+(j==0?-span:span);
                points[j].y=y;
            }
            MotionEvent ev=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,n,props,points,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
            try {activity.dispatchTouchEvent(ev);} finally {ev.recycle();}
        });
    }
    void holdTest() throws Exception {
        Rect r=photoBounds(),label=new Rect();
        waitFor("100%",2500).getBoundsInScreen(label);
        require(!label.isEmpty(),"No zoom indicator");
        float x=r.centerX(),y=r.centerY(),s=r.width()*.1f,dx=r.width()*.16f;
        Bitmap fit=capture(r),initial=capture(label);
        long start=SystemClock.uptimeMillis();
        holdEvent(start,MotionEvent.ACTION_DOWN,1,x,y,s);
        holdEvent(start,MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,x,y,s);
        pause(35);
        for(int k=1;k<=10;k++){
            holdEvent(start,MotionEvent.ACTION_MOVE,2,x,y,s*(1+k*.1f));pause(20);
        }
        pause(230);
        Bitmap zoomed=capture(r),progress=capture(label);
        for(int k=1;k<=10;k++){
            holdEvent(start,MotionEvent.ACTION_MOVE,2,x+dx*k/10,y,2*s);pause(20);
        }
        pause(230);
        Bitmap panned=capture(r),second=capture(label);
        holdEvent(start,MotionEvent.ACTION_POINTER_UP|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,x+dx,y,2*s);
        holdEvent(start,MotionEvent.ACTION_UP,1,x+dx,y,2*s);
        waitFor("200%",3500);pause(350);
        require(!fit.sameAs(zoomed)&&!zoomed.sameAs(panned),"Image did not follow moving fingers");
        require(!progress.sameAs(initial)&&progress.sameAs(second),"Unexpected live zoom readout");
        out("Held pinch changed the image and zoom indicator before release");
        out("Panning changed image pixels and kept the zoom readout stable");
        Bitmap settled=capture(r);
        require(!fit.sameAs(settled),"Pinch did not persist");
        click("Fit");waitFor("100%",3000);pause(400);
        Bitmap restored=capture(r);
        require(fit.sameAs(restored),"Fit changed the edited image");
        out("Released at 200% and Fit restored the original edited preview pixel for pixel");
        for(Bitmap b:Arrays.asList(fit,initial,zoomed,progress,panned,second,settled,restored))b.recycle();
    }
    void zoomTest() throws Exception {
        Rect rect=photoBounds();
        click("Zoom in");waitFor("140%",3000);pause(300);
        Bitmap centered=capture(rect);
        click("Zoom in");pause(220);click("Zoom in");waitFor("274%",3000);pause(350);
        runOnMainSync(()->{
            long start=SystemClock.uptimeMillis();
            for(int n=0;n<=6;n++){
                MotionEvent e=MotionEvent.obtain(start,start+n*12,n==0?MotionEvent.ACTION_DOWN:(n==6?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE),
                    rect.centerX()+rect.width()*(.35f-n*.1f),rect.centerY(),0);
                e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                activity.dispatchTouchEvent(e);e.recycle();
            }
        });
        pause(380);
        Bitmap panned=capture(rect);
        require(!panned.sameAs(centered),"No pan");
        click("Compare");waitFor("Show edits",3000);waitFor("100%",3000);pause(350);
        Bitmap original=capture(rect);
        require(!original.sameAs(panned),"Compare did not switch images");
        click("Show edits");waitFor("274%",3000);pause(400);
        Bitmap edits=capture(rect);
        require(panned.sameAs(edits),"Compare lost the viewport");
        out("COMPARE restored the panned view at 274%");
        original.recycle();edits.recycle();
        click("Crop");pause(310);
        click("1:1");pause(320);
        click("Cancel");waitFor("274%",3000);
        pause(500);
        Bitmap restored=capture(rect);
        require(restored.sameAs(panned),"Panned viewport did not return");
        out("CANCEL matched every pixel at 274%");
        for(int n=0;n<3;n++){click("Zoom out");pause(230);}
        waitFor("100%",3000);
        click("Zoom in");waitFor("140%",3000);pause(380);
        Bitmap again=capture(rect);
        require(again.sameAs(centered),"Old pan returned");
        out("RECENTER matched every pixel at 140%");
        centered.recycle();panned.recycle();restored.recycle();again.recycle();
        click("Fit");
    }
    /** Exercise a new, unique share from import to a verified crop export in one process. */
    String saveSquare(String fresh,String draftName) throws Exception {
        ContentResolver cr=ctx.getContentResolver();
        File record=new File(ctx.getNoBackupFilesDir(),"exports/"+fresh+".json");
        require(!record.exists(),"Old receipt");
        click("Export");waitFor("Export image",4000);pause(320);
        waitFor(draftName+"_edited.jpg",3500);
        click("Save to gallery");waitFor("Image saved",12000);
        JSONObject entry=new JSONObject(read(record));
        require(fresh.equals(entry.getString("projectId"))&&"SUCCEEDED".equals(entry.getString("phase")),"Wrong project");
        Uri dest=Uri.parse(entry.getString("uri"));
        require("media".equals(dest.getAuthority())&&dest.getPath().matches("/external_primary/images/media/[0-9]+"),"Unexpected gallery URI");
        String[] cols={"owner_package_name","_display_name","is_pending","width","height","mime_type","_size"};
        try(Cursor c=cr.query(dest,cols,null,null,null)){
            require(c!=null&&c.moveToFirst()&&PKG.equals(c.getString(0))&&
                c.getString(1).startsWith(draftName+"_edited")&&c.getInt(2)==0&&c.getInt(3)==3000&&
                c.getInt(4)==3000&&"image/jpeg".equals(c.getString(5))&&c.getLong(6)==entry.getLong("bytes"),"Wrong gallery result");
        }
        String hash=digest(cr.openInputStream(dest));
        require(hash.equals(entry.getString("fingerprint")),"Square output mismatch");
        BitmapFactory.Options opt=new BitmapFactory.Options();
        opt.inJustDecodeBounds=true;
        try(InputStream in=cr.openInputStream(dest)){BitmapFactory.decodeStream(in,null,opt);}
        require(opt.outWidth==3000&&opt.outHeight==3000,"Invalid crop dimensions");
        opt.inJustDecodeBounds=false;
        opt.inSampleSize=8;
        try(InputStream in=cr.openInputStream(dest)){
            Bitmap copy=BitmapFactory.decodeStream(in,null,opt);
            require(copy!=null&&copy.getWidth()==375&&copy.getHeight()==375,"Invalid crop pixels");
            copy.recycle();
        }
        click("Back to editor");waitFor("Draft saved",6000);
        long end=now()+3000;
        while(record.exists()&&now()<end)pause(25);
        require(!record.exists()&&cr.delete(dest,null,null)==1,"Failed to clean up crop");
        return hash;
    }
    void shareTest(boolean cycle) throws Exception {
        require(tag.equals("12"),"Use the 12 MP fixture");
        String reference=null;
        int count=Integer.parseInt(args.getString("n","1"));
        require(count>=1 && count<=30,"Invalid sample count");
        String fname="QA-"+UUID.randomUUID().toString().substring(0,8);
        ContentValues cv=new ContentValues();
        cv.put("_display_name",fname+".jpg");cv.put("mime_type","image/jpeg");
        cv.put("relative_path","Pictures/ImageEditor/");cv.put("is_pending",1);
        ContentResolver cr=ctx.getContentResolver();
        Uri src=cr.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),cv);
        require(src!=null,"Cannot create fixture");
        String sha=project.getJSONObject("source").getString("fingerprint");
        byte[] prior=Files.readAllBytes(new File(dir,"project.json").toPath());
        String draftName;
        try {
            try(OutputStream output=cr.openOutputStream(src,"w")){
                Files.copy(new File(dir,"source.bin").toPath(),output);
            }
            require(sha.equals(digest(cr.openInputStream(src))),"Bad fixture copy");
            try(Cursor c=cr.query(src,new String[]{"_display_name","is_pending","owner_package_name"},null,null,null)){
                require(c!=null && c.moveToFirst() && c.getInt(1)==1 && PKG.equals(c.getString(2)),"Unexpected fixture ownership");
                String display=c.getString(0);
                require(display.contains(fname),"Unrecognized fixture name");
                draftName=display.substring(0,display.lastIndexOf('.'));
            }
            Intent share=new Intent(Intent.ACTION_SEND).setClassName(PKG,"com.osama.stillframe.MainActivity")
                .setType("image/jpeg").putExtra(Intent.EXTRA_STREAM,src)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(share);waitFor("Open shared image?",4000);
            click("Cancel");pause(380);waitFor("Draft saved",5000);
            require(Arrays.equals(prior,Files.readAllBytes(new File(dir,"project.json").toPath())),"Cancel changed original draft");
            out("Share prompt cancel preserved the original project");
            for(int i=1;i<=count;i++){
                Set<String> existing=new HashSet<>(Arrays.asList(Objects.requireNonNull(root.list())));
                require(existing.size()==2,"Use only the two synthetic drafts");
                long start=now();
                ctx.startActivity(share);
                if(i==1){
                    waitFor("Open shared image?",4000);
                    start=now();click("Open");
                }
                String fresh=null;
                while(now()-start<6500 && fresh==null) {
                    String[] names=root.list();
                    if(names!=null)for(String next:names)if(!existing.contains(next)&&next.matches("[a-f0-9-]{36}")&&new File(root,next+"/project.json").isFile())fresh=next;
                    if(fresh==null)pause(8);
                }
                require(fresh!=null,"No imported draft");
                long copied=now();
                File current=new File(root,fresh);
                JSONObject saved=new JSONObject(read(new File(current,"project.json")));
                require(fresh.equals(saved.getString("id"))&&draftName.equals(saved.getString("name"))&&
                    sha.equals(saved.getJSONObject("source").getString("fingerprint")),"Unexpected import");
                waitFor("Draft saved",6000);
                Rect box=photoBounds();
                // Require non-uniform pixels from the synthetic mountain scene.
                Rect small=new Rect(box.centerX()-90,box.centerY()-110,box.centerX()+90,box.centerY()+5);
                int[] actual=pixels(capture(small));
                int min=255,max=0;
                for(int color:actual){min=Math.min(min,Color.red(color));max=Math.max(max,Color.red(color));}
                require(max-min>20,"Empty or missing preview");
                out("IMPORT,"+i+","+(copied-start)+","+(now()-copied)+","+(now()-start));
                require(sha.equals(digest(new FileInputStream(new File(current,"source.bin")))),"Local copy changed");
                require(Arrays.equals(prior,Files.readAllBytes(new File(dir,"project.json").toPath())),"Sharing changed original draft");
                if(i==count){
                    require(cr.delete(src,null,null)==1,"Test source removal failed");
                    src=null;
                }
                if(cycle || i==count){
                    click("Crop");pause(300);click("1:1");pause(150);click("Apply");pause(380);
                    waitFor("3000 × 3000 px",4000);waitFor("Draft saved",4000);
                }
                if(cycle) {
                    String hash=saveSquare(fresh,draftName);
                    if(reference==null)reference=hash;
                    require(reference.equals(hash),"Crops differed between cycles");
                    require(sha.equals(digest(new FileInputStream(new File(current,"source.bin")))),"Edit changed source");
                    out("CROP,"+i+","+hash);
                }
                click("Back");waitFor(draftName,5000);pause(170);
                if(i==count){
                    click(draftName);waitFor("3000 × 3000 px",4500);waitFor("Draft saved",4000);
                    click("Back");waitFor(draftName,5000);pause(180);
                    out("Reopened applied square crop without the external source");
                }
                click("Options for "+draftName);pause(220);click("Delete draft");
                waitFor("Delete this draft?",3000);click("Delete draft");
                long end=now()+4000;
                while (current.exists()&&now()<end)pause(30);
                require(!current.exists(),"Test draft still present");
                waitFor(name,4000);pause(260);
                if(cycle)out("CYCLE,"+i+","+Debug.getPss());
            }
        } finally {
            if(src!=null)cr.delete(src,null,null);
        }
    }
    void test(String mode) throws Exception {
        if(mode.equals("share")||mode.equals("cycle")){shareTest(mode.equals("cycle"));return;}
        if(mode.equals("zoom")){zoomTest();return;}
        if(mode.equals("hold")){holdTest();return;}
        if(mode.equals("screens")){evidence("editor");click("Objects");pause(480);evidence("objects");return;}
        if(mode.equals("slider")) {sliderTest();return;}
        if(mode.equals("reopen")) {openTest();return;}
        if(mode.equals("motion")||mode.equals("pan")) {
            require(Build.VERSION.SDK_INT>=31,"Motion test requires API 31");
            motionTest(mode.equals("pan"));
            return;
        }
        if(mode.equals("open")) { out("Editor ready");return; }
        if(mode.equals("export")||mode.equals("compare")) {
            int count=Integer.parseInt(args.getString("n","1"));
            require(count>0&&count<=30,"Invalid sample count");
            String first=null;
            for(int i=0;i<count;i++){
                Bitmap screen=mode.equals("compare")?capture(photoBounds()):null;
                click("Export");
                waitFor("Export image",5000);pause(320);
                if(tag.equals("48")){
                    AccessibilityNodeInfo n=search(ui.getRootInActiveWindow(),"Use *");
                    if(n!=null){out("Reduced offer");click("Use *");pause(240);}
                }
                waitFor(name+"_edited.jpg",5000);
                long t=now();
                AtomicBoolean running=new AtomicBoolean(true);
                List<Integer> samples=Collections.synchronizedList(new ArrayList<>());
                Thread memory=new Thread(()->{while(running.get()){samples.add((int)Debug.getPss());pause(35);}});
                memory.start();
                long ms;
                try{
                    click("Save to gallery");
                    waitFor("Image saved",12000); ms=now()-t;
                }finally{running.set(false);memory.join();}
                JSONObject entry=new JSONObject(read(journal));
                require(entry.getString("projectId").equals(id)&&entry.getString("phase").equals("SUCCEEDED"),"Wrong result");
                Uri dest=Uri.parse(entry.getString("uri"));
                require("media".equals(dest.getAuthority())&&dest.getPath().matches("/external_primary/images/media/[0-9]+"),"Unexpected output URI");
                ContentResolver cr=ctx.getContentResolver();
                String[] columns={"_display_name","owner_package_name","is_pending","mime_type","width","height","_size"};
                int w,h;
                try(Cursor c=cr.query(dest,columns,null,null,null)){
                    require(c!=null&&c.moveToFirst(),"Missing output");
                    w=c.getInt(4);h=c.getInt(5);
                    require(c.getString(0).startsWith(name+"_edited") && PKG.equals(c.getString(1)) &&
                      c.getInt(2)==0 && c.getString(3).equals("image/jpeg")&&c.getLong(6)==entry.getLong("bytes"),"Unverified media row");
                }
                String hash=digest(cr.openInputStream(dest));
                require(hash.equals(entry.getString("fingerprint")),"Published bytes mismatch");
                BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;
                try(InputStream in=cr.openInputStream(dest)){BitmapFactory.decodeStream(in,null,opt);}
                require(opt.outWidth==w&&opt.outHeight==h,"Dimension mismatch");
                if (tag.equals("12"))require(w==4000&&h==3000,"Unexpected 12 MP reduction");
                if(screen!=null)compare(screen,dest);
                if(first==null)first=hash;
                out("SAVE,"+(i+1)+","+ms+","+Collections.max(samples)+","+samples.size()+","+w+","+h+","+entry.getLong("bytes")+","+hash);
                click("Back to editor");
                waitFor("Draft saved",6000);
                long limit=now()+3000;while(journal.exists()&&now()<limit)pause(25);
                require(!journal.exists(),"Unacknowledged output");
                require(cr.delete(dest,null,null)==1,"Unable to remove test image");
                require(first.equals(hash),"Different result");
                pause(430);
            }
            return;
        }
        throw new AssertionError("Unrecognized mode");
    }
}

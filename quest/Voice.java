import android.bluetooth.*;
import android.os.*;
import android.view.*;
import android.provider.Settings;
import java.util.UUID;
import java.lang.reflect.Method;

// BLE client only registers locally for the HID++ long input report on B023.
// No descriptors, click handling, channel selection or wheel settings are changed.
final class Voice extends BluetoothGattCallback {
 static final String IME="com.onlyjco.cjime/com.kingzcheung.xime.service.XimeInputMethodService";
 static final HandlerThread thread=new HandlerThread("MX3-C4");
 static {thread.start();}
 static final Handler h=new Handler(thread.getLooper());
 static Voice active;
 static boolean wanted;
 static void log(String msg){android.util.Log.i("MX3Voice",msg);}
 static void post(Runnable r,long delay){h.postDelayed(()->{
   try{r.run();}catch(Throwable e){log("worker "+e);if(active!=null)active.close();}
 },delay);}
 static void online(boolean on){post(()->{
   wanted=on;
   if(!on && active!=null)active.close();
   if(on)post(Voice::connect,350);
 },0);}
 
 static void connect(){
   if(!wanted||active!=null)return;
   try{
     BluetoothProfile p=Probe.profile;
     if(p!=null)for(BluetoothDevice d:p.getConnectedDevices())if("MX Master 3".equals(d.getName())){
       Voice v=active=new Voice();
       v.gatt=d.connectGatt(Probe.ctx,false,v,BluetoothDevice.TRANSPORT_LE);
       post(()->{if(active==v&&!v.ready)v.close();},8000);
       return;
     }
   }catch(Throwable e){log("connect "+e);if(active!=null){active.close();return;}}
   post(Voice::connect,850);
 }
 BluetoothGatt gatt;
 boolean ready; final Buttons buttons=new Buttons();
 long down,pending; boolean enabled;
 void close(){
   if(active!=this)return;
   active=null;release(true);
   try{if(gatt!=null)gatt.close();}catch(Throwable ignored){}
   log("closed");if(wanted)post(Voice::connect,850);
 }
 public void onConnectionStateChange(BluetoothGatt g,int status,int state){
   post(()->{if(active!=this)return;
     if(status!=0||state==0)close();
     else if(state==2&&!g.discoverServices())close();
   },0);
 }
 public void onServicesDiscovered(BluetoothGatt g,int status){
   post(()->{if(active!=this)return;
     if(status==0)for(BluetoothGattService s:g.getServices())if(s.getUuid().equals(UUID.fromString("00001812-0000-1000-8000-00805f9b34fb")))
       for(BluetoothGattCharacteristic c:s.getCharacteristics())
         if(c.getInstanceId()==55&&c.getUuid().equals(UUID.fromString("00002a4d-0000-1000-8000-00805f9b34fb"))&&(c.getProperties()&16)!=0){
           ready=g.setCharacteristicNotification(c,true);
           if(ready){configure(0);log("CJIME selected "+selected()+" awake "+((PowerManager)Probe.ctx.getSystemService("power")).isInteractive());return;}
         }
     log("report unavailable");close();
   },0);
 }
 void configure(int attempt){
   if(active!=this)return;
   try{
     boolean ok=Probe.divert(195);
     if(ok){
       log("C3 armed");
       post(()->configureExtra(196,0),260);
       post(()->configureExtra(82,0),580);
       post(()->verify(0),920);
       if(attempt==0)try{Probe.notice();}catch(Throwable e){log("notice "+e);}
       return;
     }
   }catch(Throwable e){log("thumb setup "+e);}
   post(()->configure(attempt+1),attempt<5?500:5000);
 }
 void configureExtra(int cid,int attempt){
   if(active!=this)return;
   try{
     if(cid==196?Probe.divertTop():Probe.divert(cid)){log("queued "+cid);return;}
   }catch(Throwable e){log("configure "+cid+" "+e);}
   post(()->configureExtra(cid,attempt+1),attempt<4?600:6000);
 }
 final int[] cids={196,195,82};
 final boolean[] confirmed=new boolean[256];
 void verify(int k){
   if(active!=this)return;
   int cid=cids[k%3];
   if(!confirmed[cid])try{Probe.report(cid,true);}catch(Exception e){log("query "+e);}
   if(k<17)post(()->verify(k+1),430+k%3*46);
   else post(()->{if(active==this)for(int id:cids)if(!confirmed[id])log("unconfirmed "+id);},700);
 }
 void result(int cid,boolean enabled){
   if(active!=this||(cid!=196&&cid!=195&&cid!=82))return;
   confirmed[cid]=enabled;
   log("readback "+cid+" "+enabled);
   if(!enabled)post(()->{if(active==this&&!confirmed[cid])try{Probe.divert(cid);}catch(Exception e){log("restore "+e);}},130);
 }
 public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] b){
   if(c.getInstanceId()!=55||b.length!=19||b[0]!=-1||b[1]!=9)return;
   if(b[2]==0x2d&&b[3]==0){
     int cid=b[4]&255;boolean enabled=(b[5]&1)!=0;
     post(()->result(cid,enabled),0);return;
   }
   if(b[2]!=0)return;
   final long t=SystemClock.uptimeMillis();
   final byte[] data=b.clone();
   post(()->{if(active!=this||!ready)return;
     int action=buttons.read(data,t);
     if(action==Buttons.SWITCH){
       log("C3 switch");
       try{release(true);}finally{try{Probe.send();}catch(Throwable e){log("switch "+e);}}
       return;
     }
     if(action==Buttons.CANCEL){release(true);return;}
     if(action==Buttons.UP){
       boolean enter=Buttons.enter(pending,t,down!=0,false);
       release(false);
       if(enter&&awake()){
         boolean sent=key(t,0,false,KeyEvent.KEYCODE_ENTER);
         boolean up=key(t,1,false,KeyEvent.KEYCODE_ENTER);
         if(!up)key(t,1,true,KeyEvent.KEYCODE_ENTER);
         log("top enter "+sent+" "+up);
       }
       return;
     }
     if(action==Buttons.BACK){
       if(down==0&&((PowerManager)Probe.ctx.getSystemService("power")).isInteractive()){
         boolean sent=key(t,0,false,KeyEvent.KEYCODE_DEL);
         boolean up=key(t,1,false,KeyEvent.KEYCODE_DEL);
         if(!up)key(t,1,true,KeyEvent.KEYCODE_DEL);
         log("middle backspace "+sent+" "+up);
       }
       return;
     }
     if(action!=Buttons.DOWN)return;
     if(!awake())return;
     pending=t; enabled=false;
     post(()->{if(active==this&&pending==t)enabled=selected();},120);
     post(()->{
       if(active!=this||pending!=t||!enabled||!awake())return;
       if(inject(t,0,false)){
         down=t;log("C4 down");
         post(()->{if(active==this&&down==t)release(true);},179000);
       }
     },Math.max(0,t+300-SystemClock.uptimeMillis()));
   },0);
 }
 boolean awake(){return ((PowerManager)Probe.ctx.getSystemService("power")).isInteractive();}
 boolean selected(){
   try{java.lang.Process p=new ProcessBuilder("/system/bin/settings","get","secure","default_input_method").start();try{if(!p.waitFor(700,java.util.concurrent.TimeUnit.MILLISECONDS))return false;try(java.io.BufferedReader r=new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))){return IME.equals(r.readLine());}}finally{p.destroy();}}
   catch(Throwable e){log("selection "+e);return false;}
 }
 void release(boolean cancel){
   pending=0;long t=down;down=0;if(t==0)return;
   
   boolean ok=inject(t,1,cancel);
   if(!ok){cancel=true;ok=inject(t,1,true);}
   if(!ok)post(()->{if(down==0)inject(t,1,true);},120);
   log("C4 "+(cancel?"cancel":"up")+" ms="+(SystemClock.uptimeMillis()-t)+" delivered="+ok);
 }
 boolean inject(long t,int action,boolean cancel){return key(t,action,cancel,KeyEvent.KEYCODE_F12);}
 boolean key(long t,int action,boolean cancel,int code){
   try{
     Class<?> type=Class.forName("android.hardware.input.InputManagerGlobal");
     Object im=type.getMethod("getInstance").invoke(null);
     Method fn=type.getMethod("injectInputEvent",InputEvent.class,int.class);
     KeyEvent k=new KeyEvent(t,SystemClock.uptimeMillis(),action,code,0,0,-1,0,cancel?KeyEvent.FLAG_CANCELED:0,code!=KeyEvent.KEYCODE_F12?InputDevice.SOURCE_KEYBOARD:InputDevice.SOURCE_MOUSE);
     return (Boolean)fn.invoke(im,k,1);
   }catch(Throwable e){log("input "+e);return false;}
 }
}


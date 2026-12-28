import android.bluetooth.*;
import android.os.*;
import android.app.*;
import android.content.*;
import java.lang.reflect.*;
public class Probe extends ContextWrapper implements BluetoothProfile.ServiceListener {
 static Probe ctx;
 static long lastNotice=-10000;
 static void notice()throws Exception{
  long now=SystemClock.elapsedRealtime();
  if(now-lastNotice<4000)return;
  lastNotice=now;
  java.lang.reflect.Constructor<NotificationManager> ctor=NotificationManager.class.getDeclaredConstructor(Context.class,Handler.class);
  ctor.setAccessible(true);
  NotificationManager m=ctor.newInstance(ctx,new Handler(Looper.getMainLooper()));

  String channel="mx3_switch";
  NotificationChannel ch=new NotificationChannel(channel,"MX3 Switch",4);
  ch.setSound(null,null);ch.setShowBadge(false);
  m.createNotificationChannel(ch);
  Notification n=new Notification.Builder(ctx,channel).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setContentTitle("MX Master 3").setContentText("\u5df2\u8fde\u63a5 Quest 3").setPriority(2).setTimeoutAfter(2500).build();
  m.notify("mx3switch",361,n);
  log("Quest notice posted");
 }
 public Probe(Context c){super(c);}
 public String getPackageName(){return "com.android.shell";}
 public String getOpPackageName(){return getPackageName();}
 public Context getApplicationContext(){return this;}
 public AttributionSource getAttributionSource(){return new AttributionSource.Builder(2000).setPackageName(getPackageName()).build();}
 static volatile BluetoothProfile profile;
 static final String dir="/data/local/tmp/mx3switch/";
 static java.nio.channels.FileLock lock;
 static void log(String s){android.util.Log.i("MX3Switch",s);}
 public void onServiceDisconnected(int p){profile=null;}
 public void onServiceConnected(int p,BluetoothProfile b){profile=b;log("HID ready");}
 // MX Master 3 B023: REPROG_CONTROLS_V4 at 09, CID C4. Temporary diversion only.
 static boolean divertTop(){
  try{
   BluetoothProfile b=profile;
   if(b!=null)for(BluetoothDevice d:b.getConnectedDevices())if("MX Master 3".equals(d.getName())){
    String msg="11FF093B00C4030000"+"0000000000000000000000";
    boolean ok=(Boolean)b.getClass().getMethod("setReport",BluetoothDevice.class,byte.class,String.class).invoke(b,d,(byte)2,msg);
    log("temporary top diversion queued "+ok);
    if(!ok)return false;
    SystemClock.sleep(90);
    String wheel="11FF0D1B02FF00"+"00000000000000000000000000";
    boolean fixed=(Boolean)b.getClass().getMethod("setReport",BluetoothDevice.class,byte.class,String.class).invoke(b,d,(byte)2,wheel);
    log("fixed ratchet queued "+fixed);
    return fixed;
   }
  }catch(Exception e){log("top diversion "+e);}
  return false;
 }
 static void send()throws Exception{
  BluetoothProfile b=profile;
  if(b!=null)for(BluetoothDevice d:b.getConnectedDevices())if("MX Master 3".equals(d.getName())){
   String msg="11FF0A1B00000000000000000000000000000000";
   log("channel 1 queued "+b.getClass().getMethod("setReport",BluetoothDevice.class,byte.class,String.class).invoke(b,d,(byte)2,msg));
   return;
  }
  log("HID unavailable");
 }
 static void run(){
  log("gesture daemon ready");
  Voice.online(true);
 }
 static boolean divert(int cid)throws Exception{return report(cid,false);}
 static boolean report(int cid,boolean read)throws Exception{
  BluetoothProfile b=profile;
  if(b!=null)for(BluetoothDevice d:b.getConnectedDevices())if("MX Master 3".equals(d.getName())){
   String msg=String.format(java.util.Locale.ROOT,read?"11FF092D00%02X000000":"11FF093B00%02X030000",cid)+"0000000000000000000000";
   return (Boolean)b.getClass().getMethod("setReport",BluetoothDevice.class,byte.class,String.class).invoke(b,d,(byte)2,msg);
  }
  return false;
 }
 public static void main(String[] args)throws Exception{
 Thread.setDefaultUncaughtExceptionHandler((th,e)->{e.printStackTrace();System.exit(1);});
 lock=new java.io.RandomAccessFile(dir+"lock","rw").getChannel().tryLock();
 if(lock==null)return;
 Looper.prepareMainLooper();
 Class<?> c=Class.forName("android.app.ActivityThread");
 Object t=c.getMethod("systemMain").invoke(null);
 ctx=new Probe(((Context)c.getMethod("getSystemContext").invoke(t)).createPackageContext("com.android.shell",0));
 Class<?> sm=Class.forName("android.os.BluetoothServiceManager");
 Class.forName("android.bluetooth.BluetoothFrameworkInitializer").getMethod("setBluetoothServiceManager",sm).invoke(null,sm.getConstructor().newInstance());
 BluetoothAdapter a=(BluetoothAdapter)BluetoothAdapter.class.getMethod("createAdapter",AttributionSource.class).invoke(null,ctx.getAttributionSource());
 if(!a.getProfileProxy(ctx,ctx,4))throw new Exception("no HID profile");
 new Thread(Probe::run).start();
 Looper.loop();
 }
}

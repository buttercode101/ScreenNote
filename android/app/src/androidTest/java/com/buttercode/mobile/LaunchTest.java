package com.buttercode.mobile;
import androidx.test.ext.junit.runners.AndroidJUnit4;import androidx.test.platform.app.InstrumentationRegistry;import androidx.test.core.app.ActivityScenario;import android.content.*;import android.graphics.Bitmap;import java.io.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;import org.junit.Test;import org.junit.runner.RunWith;import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class) public class LaunchTest {
 private void nativeText(String text,boolean tap)throws Exception{for(int n=0;n<50;n++){android.view.accessibility.AccessibilityNodeInfo root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();if(root!=null){java.util.List<android.view.accessibility.AccessibilityNodeInfo> found=root.findAccessibilityNodeInfosByText(text);for(android.view.accessibility.AccessibilityNodeInfo node:found){if(node.getText()==null||!text.equalsIgnoreCase(node.getText().toString()))continue;if(!tap)return;while(node!=null&&!node.isClickable())node=node.getParent();if(node!=null&&node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return;}}Thread.sleep(100);}fail("Native control unavailable: "+text);}
 private String nativeTree(android.view.accessibility.AccessibilityNodeInfo n){if(n==null)return "none";StringBuilder s=new StringBuilder();s.append("["+n.getClassName()+" text="+n.getText()+" description="+n.getContentDescription()+" clickable="+n.isClickable()+"]");for(int i=0;i<n.getChildCount();i++)s.append(nativeTree(n.getChild(i)));return s.toString();}
 private ActivityScenario<MainActivity> launch(){Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();Intent intent=context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());assertNotNull(intent);return ActivityScenario.launch(intent);}
 private String js(ActivityScenario<MainActivity> scenario,String expression)throws Exception{CountDownLatch ready=new CountDownLatch(1);AtomicReference<String> value=new AtomicReference<>();scenario.onActivity(a->a.web.evaluateJavascript(expression,v->{value.set(v);ready.countDown();}));assertTrue("WebView evaluation timed out",ready.await(10,TimeUnit.SECONDS));return value.get();}
 private void ready(ActivityScenario<MainActivity> scenario)throws Exception{for(int n=0;n<80;n++){String v=js(scenario,"document.readyState==='complete'&&!!document.querySelector('#app h1,#root h1')&&document.body.innerText.length>120");if("true".equals(v))return;Thread.sleep(250);}fail("The packaged app did not render usable content.");}
 @androidx.test.filters.SdkSuppress(minSdkVersion=29) @Test public void assetsAndNativeBridgeLoadOffline()throws Exception{
  Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();try(InputStream in=context.getAssets().open("web/index.html")){assertTrue(in.read()!=-1);}
  try(ActivityScenario<MainActivity> scenario=launch()){
   ready(scenario);assertEquals("true",js(scenario,"typeof window.AppHost!=='undefined'&&typeof window.AndroidFiles?.exportUrl==='function'"));
   scenario.onActivity(a->{a.web.getSettings().setBlockNetworkLoads(true);a.web.loadUrl(BuildConfig.APP_ORIGIN+"/?offlineSmoke=1");});for(int n=0;n<80;n++){if("true".equals(js(scenario,"location.search.includes('offlineSmoke=1')&&document.readyState==='complete'&&!!document.querySelector('#app h1,#root h1')")))break;Thread.sleep(250);}ready(scenario);
   saveScreenshot(scenario,context,"offline");
   assertEquals("false",js(scenario,"document.body.innerText.includes('We couldn’t open your workspace')||document.body.innerText.includes('We couldn’t open your local library')"));
   assertEquals("false",js(scenario,"document.documentElement.scrollWidth>innerWidth+2"));

  }
 }
 private void saveScreenshot(ActivityScenario<MainActivity> scenario,Context context,String label)throws Exception{
  CountDownLatch painted=new CountDownLatch(1);scenario.onActivity(a->a.web.postVisualStateCallback(System.nanoTime(),new android.webkit.WebView.VisualStateCallback(){@Override public void onComplete(long id){painted.countDown();}}));assertTrue("WebView did not commit its rendered frame",painted.await(10,TimeUnit.SECONDS));
  InstrumentationRegistry.getInstrumentation().waitForIdleSync();Thread.sleep(600);
  Bitmap image=InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();assertNotNull("No emulator screenshot",image);
  android.content.ContentValues values=new android.content.ContentValues();values.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME,BuildConfig.APPLICATION_ID+"-"+label+".png");values.put(android.provider.MediaStore.Images.Media.MIME_TYPE,"image/png");String mode=context.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE?"landscape":context.getResources().getConfiguration().smallestScreenWidthDp>=600?"tablet":"phone";values.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,"Pictures/AndroidAcceptance/"+mode);android.net.Uri uri=context.getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);assertNotNull(uri);try(OutputStream out=context.getContentResolver().openOutputStream(uri)){assertNotNull(out);assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));}image.recycle();
 }
 @androidx.test.filters.SdkSuppress(minSdkVersion=29) @Test public void integratedChromeTracksThemeAndDoesNotStealContentSpace()throws Exception{
  Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
  try(ActivityScenario<MainActivity> scenario=launch()){
   ready(scenario);
   assertEquals("true",js(scenario,"window.__ANDROID_APP__===true"));
   assertEquals("false",js(scenario,"document.body.innerText.includes('Offline support could not be enabled in this browser.')"));
   js(scenario,"(()=>{const d=document.getElementById('record-setup');if(d)d.open=true})()");
   for(int n=0;n<60&&!"1".equals(js(scenario,"document.querySelectorAll('[data-android-menu]').length"));n++)Thread.sleep(100);
   assertEquals("1",js(scenario,"document.querySelectorAll('[data-android-menu]').length"));
   scenario.onActivity(a->{android.view.ViewGroup parent=(android.view.ViewGroup)a.web.getParent();assertSame("No native toolbar may sit below the product",a.web,parent.getChildAt(parent.getChildCount()-1));});
   if(BuildConfig.SCREEN_CAPTURE){
    assertEquals("2",js(scenario,"document.querySelectorAll('[data-android-capture] button').length"));
    assertEquals("true",js(scenario,"Array.from(document.querySelectorAll('[data-android-capture] button')).every(b=>b.getBoundingClientRect().height>=48&&!b.disabled)"));
    assertEquals("false",js(scenario,"document.body.innerText.includes('Use Record screen below')"));
    assertEquals("false",js(scenario,"Array.from(document.querySelectorAll('.capture-panel .capture-setup > .capture-actions > .toggle-option,.capture-panel .capture-setup > .capture-actions > button,.capture-panel .capture-setup > .capture-advanced')).some(el=>getComputedStyle(el).display!=='none'&&getComputedStyle(el).visibility!=='hidden')"));
    assertEquals("true",js(scenario,"!!document.querySelector('[data-android-capture-note]')&&document.querySelector('[data-android-capture-note]').innerText.includes('System audio and camera bubble are not available')"));
    assertEquals("true",js(scenario,"(()=>{const w=document.querySelector('.capture-panel .capture-unavailable');return !w||getComputedStyle(w).display==='none'})()"));
    assertEquals("true",js(scenario,"document.querySelector('.capture-panel .capture-copy p').innerText.includes('Android’s native screen-capture prompt')"));
   }
   boolean themes="true".equals(js(scenario,"!!document.querySelector('[data-action=theme],#themeBtn,button[aria-label=\"Toggle appearance\"]')"));
   for(String theme:themes?new String[]{"light","dark"}:new String[]{"light"}){
    js(scenario,"document.documentElement.dataset.theme='"+theme+"'");
    AtomicBoolean matched=new AtomicBoolean(false);
    for(int n=0;n<60;n++){
     scenario.onActivity(a->{boolean light=androidx.core.view.WindowCompat.getInsetsController(a.getWindow(),a.getWindow().getDecorView()).isAppearanceLightStatusBars();matched.set(light==!theme.equals("dark"));});
     if(matched.get())break;Thread.sleep(100);
    }
    assertTrue("System-bar icons did not follow "+theme,matched.get());Thread.sleep(250);
    assertEquals("false",js(scenario,"document.documentElement.scrollWidth>innerWidth+2"));
    assertEquals("true",js(scenario,"(()=>{const r=document.querySelector('[data-android-menu]').getBoundingClientRect();return r.width>=40&&r.height>=40&&r.right<=innerWidth+1})()"));
    saveScreenshot(scenario,context,theme);
   }
   // Re-rendering an app screen must not duplicate the native controls.
   js(scenario,"window.requestAndroidHome&&window.requestAndroidHome()");Thread.sleep(400);
   assertEquals("1",js(scenario,"document.querySelectorAll('[data-android-menu]').length"));
   scenario.onActivity(a->a.web.getSettings().setTextZoom(140));Thread.sleep(400);
   assertEquals("false",js(scenario,"document.documentElement.scrollWidth>innerWidth+2"));
   saveScreenshot(scenario,context,"large-text");scenario.onActivity(a->a.web.getSettings().setTextZoom(100));
   js(scenario,"document.querySelector('[data-android-menu]').click()");Thread.sleep(300);
   android.view.accessibility.AccessibilityNodeInfo screen=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();assertNotNull(screen);assertFalse("App menu did not open",screen.findAccessibilityNodeInfosByText("App controls").isEmpty());
   saveScreenshot(scenario,context,"app-menu");
   nativeText("Refresh page",true);nativeText("Refresh this page?",false);nativeText("Keep editing",true);
   ready(scenario);
   if(BuildConfig.SCREEN_CAPTURE){
    js(scenario,"document.querySelector('[data-android-action=recordScreen]').click()");nativeText("Recording quality",false);nativeText("Continue",true);nativeText("Record your screen",false);nativeText("Cancel",true);
    assertEquals("true",js(scenario,"!!document.querySelector('[data-android-capture]')"));
   }
  }
 }

 @Test public void nativeExportRequiresExactSequentialBytes()throws Exception{Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();ExportStore store=new ExportStore(context.getCacheDir());String token=store.begin("invoice.pdf","application/pdf",4);try{store.chunk(token,1,"JVBERg==");fail("Out-of-order export accepted");}catch(IOException expected){}store.chunk(token,0,"JVBERg==");File file=store.finish(token);assertEquals(4,file.length());try(InputStream in=new FileInputStream(file)){assertEquals('%',in.read());}assertTrue(file.delete());store.abort();}
 private void nativeTapFirstListItem()throws Exception{
  for(int n=0;n<50;n++){
   android.view.accessibility.AccessibilityNodeInfo root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();
   if(root!=null){
    java.util.List<android.view.accessibility.AccessibilityNodeInfo> lists=root.findAccessibilityNodeInfosByViewId("android:id/select_dialog_listview");
    if(!lists.isEmpty()&&lists.get(0).getChildCount()>0){
     android.view.accessibility.AccessibilityNodeInfo item=lists.get(0).getChild(0);
     while(item!=null&&!item.isClickable())item=item.getParent();
     if(item!=null&&item.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return;
    }
   }
   Thread.sleep(100);
  }
  fail("No native recording row was available to open.");
 }
 private void startNativeRecording(ActivityScenario<MainActivity> scenario,Context context)throws Exception{
  ready(scenario);context.getSharedPreferences("capture",Context.MODE_PRIVATE).edit().putBoolean("notificationsAsked",true).apply();js(scenario,"(()=>{const d=document.getElementById('record-setup');if(d)d.open=true;document.querySelector('[data-android-action=recordScreen]').click()})()");
  nativeText("Recording quality",false);nativeText("Continue",true);nativeText("Screen only",true);
  // Read the actual system dialog. Android 15 offers a scope selector; choose the entire test screen.
  boolean consent=false;
  for(int n=0;n<50&&!consent;n++){
   android.view.accessibility.AccessibilityNodeInfo root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();
   if(root!=null){
    java.util.List<android.view.accessibility.AccessibilityNodeInfo> scope=root.findAccessibilityNodeInfosByText("A single app");
    if(!scope.isEmpty()){android.view.accessibility.AccessibilityNodeInfo node=scope.get(0);while(node!=null&&!node.isClickable())node=node.getParent();if(node!=null)node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);Thread.sleep(300);nativeText("Entire screen",true);Thread.sleep(300);}
    root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();
    if(root!=null)for(String label:new String[]{"Start","Start now","Start recording"})for(android.view.accessibility.AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText(label))if(node.getText()!=null&&label.equalsIgnoreCase(node.getText().toString())){while(node!=null&&!node.isClickable())node=node.getParent();if(node!=null&&node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))consent=true;}
   }
   if(!consent)Thread.sleep(200);
  }
  if(!consent){saveScreenshot(scenario,context,"capture-consent-blocked");android.view.accessibility.AccessibilityNodeInfo root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();System.out.println("CAPTURE_CONSENT_UI "+nativeTree(root));}assertTrue("Native screen-sharing consent was not completed",consent);
  for(int n=0;n<60&&!ScreenRecordingService.active;n++)Thread.sleep(200);
  assertTrue("Native recorder did not start",ScreenRecordingService.active);
 }
 private String stopNativeRecording(ActivityScenario<MainActivity> scenario,Context context)throws Exception{
  String name=ScreenRecordingService.activeFileName;
  js(scenario,"document.querySelector('[data-android-action=recordScreen]').click()");nativeText("Stop recording",true);
  for(int n=0;n<60&&ScreenRecordingService.active;n++)Thread.sleep(200);
  assertFalse("Native recorder did not stop",ScreenRecordingService.active);
  assertEquals("true",js(scenario,"(()=>{const w=document.querySelector('.capture-panel .capture-unavailable');return !w||getComputedStyle(w).display==='none'})()"));
  assertEquals("false",js(scenario,"document.body.innerText.includes('Offline support could not be enabled in this browser.')"));
  File video=new File(new File(context.getFilesDir(),"recordings"),name);assertTrue(video.exists());assertTrue(video.length()>0);
  return name;
 }
 private long nativeVideoDurationMs(Context context,String name)throws Exception{
  File video=new File(new File(context.getFilesDir(),"recordings"),name);
  android.media.MediaMetadataRetriever media=new android.media.MediaMetadataRetriever();media.setDataSource(video.getAbsolutePath());long duration=Long.parseLong(media.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION));System.out.println("NATIVE_VIDEO_DURATION_MS "+duration+" bytes="+video.length());assertNotNull(media.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));media.release();return duration;
 }
 @androidx.test.filters.SdkSuppress(minSdkVersion=35) @Test public void nativeScreenRecordingSurvivesOneMinute()throws Exception{
  Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
  android.content.res.Configuration cfg=context.getResources().getConfiguration();
  org.junit.Assume.assumeTrue("Long native capture runs once, in phone portrait mode",cfg.smallestScreenWidthDp<600&&cfg.orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT);
  try(ActivityScenario<MainActivity> scenario=launch()){
   startNativeRecording(scenario,context);
   String name=ScreenRecordingService.activeFileName;
   // Real elapsed capture on the emulator. No synthetic MediaRecorder or file-size mocks.
   Thread.sleep(65000);assertTrue("Recorder stopped before 65 seconds",ScreenRecordingService.active);
   stopNativeRecording(scenario,context);
   long duration=nativeVideoDurationMs(context,name);
   assertTrue("Native video shorter than a minute",duration>=60000);
   saveScreenshot(scenario,context,"native-recording-survives");
  }finally{context.startService(new Intent(context,ScreenRecordingService.class).setAction(ScreenRecordingService.STOP));}
 }
 @androidx.test.filters.SdkSuppress(minSdkVersion=35) @Test public void nativeRecordingImportsIntoEditor()throws Exception{
  Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
  android.content.res.Configuration cfg=context.getResources().getConfiguration();
  org.junit.Assume.assumeTrue("Native import runs once, in phone portrait mode",cfg.smallestScreenWidthDp<600&&cfg.orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT);
  try(ActivityScenario<MainActivity> scenario=launch()){
   startNativeRecording(scenario,context);
   // Short clip for import: decoding a 65s H.264 stream on the swiftshader
   // emulator can kill the WebView renderer before the player reports duration.
   Thread.sleep(6000);assertTrue("Recorder stopped before 6 seconds",ScreenRecordingService.active);
   String name=stopNativeRecording(scenario,context);String id=name.substring(0,name.length()-4);
   long duration=nativeVideoDurationMs(context,name);
   assertTrue("Native video shorter than 5 seconds",duration>=5000);
   js(scenario,"document.querySelector('[data-android-action=openRecordings]').click()");nativeText("Recordings on this device",false);
   nativeTapFirstListItem();
   // The native recording must import from the bundled app shell and private file bridge with all network access disabled.
   scenario.onActivity(a->a.web.getSettings().setBlockNetworkLoads(true));
   nativeText("Review and share in ScreenNote",true);
   boolean imported=false;
   for(int n=0;n<100;n++){
    String state=js(scenario,"(()=>{const d=document.querySelector('.preview-workspace'),v=d?.querySelector('video'),h=d?.querySelector('#preview-heading');return !!d&&!!v&&!!h&&h.textContent.includes('ScreenNote native recording')&&v.src.startsWith('blob:')})()");
    if("true".equals(state)){imported=true;break;}Thread.sleep(200);
   }
   assertTrue("Native recording was not imported into the private preview/editor workflow",imported);
   String playback="pending";boolean metadataReady=false;
   for(int n=0;n<100;n++){
    playback=new org.json.JSONTokener(js(scenario,"(()=>{const v=document.querySelector('.preview-workspace video');return String(!!v)+' '+String(v?.duration||0)+' '+String(v?.readyState||0)})()")).nextValue().toString();
    try{String[] values=playback.split(" ");metadataReady=values.length>=3&&"true".equals(values[0])&&Double.isFinite(Double.parseDouble(values[1]))&&Double.parseDouble(values[1])>=5&&Integer.parseInt(values[2])>=1;}catch(RuntimeException ignored){}
    if(metadataReady)break;Thread.sleep(200);
   }
   System.out.println("NATIVE_PREVIEW "+playback);
   assertTrue("Imported video metadata did not become ready within 20 seconds: "+playback,metadataReady);
   js(scenario,"window.__nf=null;fetch('/__native_recordings/"+id+"').then(async r=>{window.__nf=String(r.ok)+' '+r.headers.get('content-type')+' '+String((await r.blob()).size)}).catch(e=>{window.__nf='fetch failed '+e})");
   String served="pending";for(int n=0;n<50;n++){served=js(scenario,"window.__nf||'pending'");if(served.startsWith("\""))served=served.substring(1,served.length()-1);if(!"pending".equals(served))break;Thread.sleep(200);}
   System.out.println("NATIVE_IMPORT_FETCH "+served);
   File recorded=new File(new File(context.getFilesDir(),"recordings"),name);
   assertTrue("Native recording not served byte-identically: "+served+" file="+recorded.length(), served.startsWith("true video/mp4 ")&&served.endsWith(" "+recorded.length()));
   assertEquals("false",js(scenario,"document.documentElement.scrollWidth>innerWidth+2"));saveScreenshot(scenario,context,"native-recording-import");
  }finally{context.startService(new Intent(context,ScreenRecordingService.class).setAction(ScreenRecordingService.STOP));}
 }

}

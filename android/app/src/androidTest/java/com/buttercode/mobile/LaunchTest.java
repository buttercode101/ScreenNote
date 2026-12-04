package com.buttercode.mobile;
import androidx.test.ext.junit.runners.AndroidJUnit4;import androidx.test.platform.app.InstrumentationRegistry;import androidx.test.core.app.ActivityScenario;import android.content.*;import android.graphics.Bitmap;import java.io.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;import org.junit.Test;import org.junit.runner.RunWith;import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class) public class LaunchTest {
 private boolean tryNativeText(String text,boolean tap)throws Exception{for(int n=0;n<50;n++){android.view.accessibility.AccessibilityNodeInfo root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();if(root!=null){java.util.List<android.view.accessibility.AccessibilityNodeInfo> found=root.findAccessibilityNodeInfosByText(text);for(android.view.accessibility.AccessibilityNodeInfo node:found){String value=node.getText()!=null?node.getText().toString():String.valueOf(node.getContentDescription());if(!value.toLowerCase(java.util.Locale.ROOT).contains(text.toLowerCase(java.util.Locale.ROOT)))continue;if(!tap)return true;while(node!=null&&!node.isClickable())node=node.getParent();if(node!=null&&node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return true;}}Thread.sleep(100);}return false;} private void nativeText(String text,boolean tap)throws Exception{assertTrue("Native control unavailable: "+text,tryNativeText(text,tap));}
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
 @androidx.test.filters.SdkSuppress(minSdkVersion=29) @Test public void integratedChromeTracksThemeAndUsesPrimaryNativeCaptureAction()throws Exception{
  Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
  try(ActivityScenario<MainActivity> scenario=launch()){
   ready(scenario);
   assertEquals("true",js(scenario,"window.__ANDROID_APP__===true&&typeof window.AndroidNative?.recordScreen==='function'"));
   assertEquals("false",js(scenario,"document.body.innerText.includes('Offline support could not be enabled in this browser.')"));
   assertEquals("1",js(scenario,"document.querySelectorAll('.capture-panel .capture-actions > button').length"));
   assertEquals("true",js(scenario,"(()=>{const b=document.querySelector('.capture-panel .capture-actions > button');return !!b&&b.innerText.includes('Record screen')&&!b.disabled&&b.getBoundingClientRect().height>=44})()"));
   assertEquals("false",js(scenario,"document.querySelectorAll('[data-android-capture],[data-android-capture-note]').length>0"));
   assertEquals("1",js(scenario,"document.querySelectorAll('.capture-panel .capture-actions input[type=checkbox]').length"));
   boolean themes="true".equals(js(scenario,"!!document.querySelector('[data-action=theme],#themeBtn,button[aria-label=Toggle appearance]')"));
   for(String theme:themes?new String[]{"light","dark"}:new String[]{"light"}){
    js(scenario,"document.documentElement.dataset.theme='"+theme+"'");
    AtomicBoolean matched=new AtomicBoolean(false);
    for(int n=0;n<60;n++){scenario.onActivity(a->{boolean light=androidx.core.view.WindowCompat.getInsetsController(a.getWindow(),a.getWindow().getDecorView()).isAppearanceLightStatusBars();matched.set(light==!theme.equals("dark"));});if(matched.get())break;Thread.sleep(100);}
    assertTrue("System-bar icons did not follow "+theme,matched.get());
    assertEquals("false",js(scenario,"document.documentElement.scrollWidth>innerWidth+2"));
    saveScreenshot(scenario,context,theme);
   }
   js(scenario,"document.querySelector('[data-android-menu]').click()");Thread.sleep(300);
   android.view.accessibility.AccessibilityNodeInfo screen=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();assertNotNull(screen);assertFalse("App menu did not open",screen.findAccessibilityNodeInfosByText("App controls").isEmpty());
   nativeText("Record screen / stop",false);nativeText("Recordings",false);saveScreenshot(scenario,context,"app-menu");
   nativeText("Refresh page",true);nativeText("Refresh this page?",false);nativeText("Keep editing",true);ready(scenario);
   assertEquals("1",js(scenario,"document.querySelectorAll('.capture-panel .capture-actions > button').length"));
   scenario.onActivity(a->a.web.getSettings().setTextZoom(140));Thread.sleep(400);
   assertEquals("false",js(scenario,"document.documentElement.scrollWidth>innerWidth+2"));
   scenario.onActivity(a->a.web.getSettings().setTextZoom(100));
  }
 }
 @Test public void androidBuildTargetsBundledCloudflareApp()throws Exception{assertEquals("https://screennote-dev.buttercoder-dev.workers.dev",BuildConfig.APP_ORIGIN);assertTrue(BuildConfig.BUNDLED_OFFLINE);assertTrue(BuildConfig.SCREEN_CAPTURE);}
 @androidx.test.filters.SdkSuppress(minSdkVersion=26) @Test public void nativeShellUsesDeviceViewportAndBrandedAdaptiveIcon()throws Exception{
  Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
  try(ActivityScenario<MainActivity> scenario=launch()){
   ready(scenario);
   assertTrue("WebView must honor the HTML device-width viewport",js(scenario,"(()=>{const m=document.querySelector('meta[name=viewport]');return !!m&&/width\\s*=\\s*device-width/.test(m.content)&&innerWidth>300&&Math.abs(innerWidth-screen.width)<=2})()").equals("true"));
   scenario.onActivity(a->{android.webkit.WebSettings settings=a.web.getSettings();assertTrue("Wide viewport support is required to honor the page viewport meta tag",settings.getUseWideViewPort());assertFalse("Native shell must not force overview-mode desktop zoom",settings.getLoadWithOverviewMode());assertEquals("Native shell text zoom must remain at the web design scale",100,settings.getTextZoom());assertTrue("WebView scale must be finite and positive",a.web.getScale()>0.0f&&Float.isFinite(a.web.getScale()));});
  }
  android.graphics.drawable.Drawable icon=context.getPackageManager().getApplicationIcon(context.getPackageName());
  assertTrue("Launcher must use Android's adaptive icon format",android.os.Build.VERSION.SDK_INT<26||icon instanceof android.graphics.drawable.AdaptiveIconDrawable);
  assertNotNull("Launcher icon must render",icon.getConstantState());
  if(android.os.Build.VERSION.SDK_INT>=33)assertNotNull("Android 13+ themed icons require a monochrome layer",((android.graphics.drawable.AdaptiveIconDrawable)icon).getMonochrome());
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
 private void startNativeRecording(ActivityScenario<MainActivity> scenario,Context context)throws Exception{ready(scenario);context.getSharedPreferences("capture",Context.MODE_PRIVATE).edit().putBoolean("notificationsAsked",true).apply();js(scenario,"(()=>{const m=document.querySelector('.capture-panel .capture-actions input[type=checkbox]');if(m&&m.checked)m.click()})()");Thread.sleep(300);js(scenario,"document.querySelector('.capture-panel .capture-actions > button').click()");completeNativeConsent(scenario,context);}
 private void startNativeRecordingOffline(ActivityScenario<MainActivity> scenario,Context context)throws Exception{
  ready(scenario);
  scenario.onActivity(a->{a.web.getSettings().setBlockNetworkLoads(true);a.web.reload();});
  boolean readyOffline=false;
  for(int n=0;n<80;n++){String state=js(scenario,"document.readyState==='complete'&&!!document.querySelector('.capture-panel .capture-actions > button')&&!!document.querySelector('.capture-panel .capture-actions input[type=checkbox]')&&window.__ANDROID_APP__===true&&window.__SN_NATIVE_CAPTURE_ENABLED__===true&&typeof window.AndroidNative?.recordScreen==='function'");if("true".equals(state)){readyOffline=true;break;}Thread.sleep(250);}
  assertTrue("Packaged PWA did not boot with network blocked and native capture bridge available",readyOffline);
  context.getSharedPreferences("capture",Context.MODE_PRIVATE).edit().putBoolean("notificationsAsked",true).apply();
  js(scenario,"(()=>{const m=document.querySelector('.capture-panel .capture-actions input[type=checkbox]');if(m&&m.checked)m.click()})()");
  Thread.sleep(300);
  assertEquals("Microphone should be off for the offline native capture acceptance path","false",js(scenario,"(()=>{const m=document.querySelector('.capture-panel .capture-actions input[type=checkbox]');return m?m.checked:false})()"));
  js(scenario,"document.querySelector('.capture-panel .capture-actions > button').click()");
  boolean nativeRequested=false;
  for(int n=0;n<40;n++){if("true".equals(js(scenario,"window.__SN_RECORD_CLICKED__===true&&window.__SN_NATIVE_REQUESTED__===true"))){nativeRequested=true;break;}Thread.sleep(100);}
  assertTrue("Record button did not dispatch the native capture request",nativeRequested);
  completeNativeConsent(scenario,context);
 }
 private void completeNativeConsent(ActivityScenario<MainActivity> scenario,Context context)throws Exception{
  boolean consent=false,evidenceSaved=false;
  for(int n=0;n<50&&!consent;n++){
   android.view.accessibility.AccessibilityNodeInfo root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();
   if(root!=null){
    if(!evidenceSaved){System.out.println("CAPTURE_CONSENT_INITIAL_UI "+nativeTree(root));saveScreenshot(scenario,context,"capture-consent-ui");evidenceSaved=true;}
    // The native request is explicitly scoped to the default display on API 34+;
    // only the system user-approval button should remain in the consent sheet.
    root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();
    if(root!=null)for(String label:new String[]{"Start","Start now","Start recording","Share screen"})for(android.view.accessibility.AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText(label)){String value=node.getText()!=null?node.getText().toString():String.valueOf(node.getContentDescription());if(value.toLowerCase(java.util.Locale.ROOT).contains(label.toLowerCase(java.util.Locale.ROOT))){while(node!=null&&!node.isClickable())node=node.getParent();if(node!=null&&node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))consent=true;}}
   }
   if(!consent)Thread.sleep(200);
  }
  if(!consent){saveScreenshot(scenario,context,"capture-consent-blocked");android.view.accessibility.AccessibilityNodeInfo root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();System.out.println("CAPTURE_CONSENT_FINAL_UI "+nativeTree(root));}
  assertTrue("Native screen-sharing consent was not completed",consent);
  for(int n=0;n<60&&!ScreenRecordingService.active;n++)Thread.sleep(200);
  assertTrue("Native recorder did not start",ScreenRecordingService.active);
 }
 private String stopNativeRecording(ActivityScenario<MainActivity> scenario,Context context)throws Exception{
  String name=ScreenRecordingService.activeFileName;
  js(scenario,"document.querySelector('.record-controls button.danger').click()");
  for(int n=0;n<60&&ScreenRecordingService.active;n++)Thread.sleep(200);
  assertFalse("Native recorder did not stop",ScreenRecordingService.active);
  assertEquals("true",js(scenario,"(()=>{const w=document.querySelector('.capture-panel .capture-unavailable');return !w||getComputedStyle(w).display==='none'})()"));
  // The native SAVED broadcast navigates the WebView. Do not evaluate JavaScript
  // against the document being destroyed: Chromium may never deliver that callback.
  AtomicBoolean importRoute=new AtomicBoolean(false);
  for(int n=0;n<100&&!importRoute.get();n++){
   scenario.onActivity(a->{String url=a.web.getUrl();importRoute.set(url!=null&&url.contains("nativeRecording="));});
   if(!importRoute.get())Thread.sleep(100);
  }
  assertTrue("Saved native recording did not open the editor import route; WebView URL was not updated",importRoute.get());
  ready(scenario);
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
  ActivityScenario<MainActivity> scenario=launch();String name="";
  try{
   startNativeRecordingOffline(scenario,context);
   name=ScreenRecordingService.activeFileName;
   // Real elapsed capture on the emulator. No synthetic MediaRecorder or file-size mocks.
   Thread.sleep(65000);assertTrue("Recorder stopped before 65 seconds",ScreenRecordingService.active);
   saveScreenshot(scenario,context,"native-recording-survives");
  }finally{
   // Close the WebView before stopping this long clip. The separate short-clip
   // test covers auto-import; this test isolates recorder durability from video decoding.
   scenario.close();
   context.startService(new Intent(context,ScreenRecordingService.class).setAction(ScreenRecordingService.STOP));
  }
  for(int n=0;n<60&&ScreenRecordingService.active;n++)Thread.sleep(200);
  assertFalse("Native recorder did not stop and save after the activity closed",ScreenRecordingService.active);
  long duration=nativeVideoDurationMs(context,name);
  assertTrue("Native video shorter than a minute",duration>=60000);
 }
 @androidx.test.filters.SdkSuppress(minSdkVersion=35) @Test public void nativeRecordingImportsIntoEditor()throws Exception{
  Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
  android.content.res.Configuration cfg=context.getResources().getConfiguration();
  org.junit.Assume.assumeTrue("Native import runs once, in phone portrait mode",cfg.smallestScreenWidthDp<600&&cfg.orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT);
  try(ActivityScenario<MainActivity> scenario=launch()){
   startNativeRecordingOffline(scenario,context);
   // Short clip for import: decoding a 65s H.264 stream on the swiftshader
   // emulator can kill the WebView renderer before the player reports duration.
   Thread.sleep(6000);assertTrue("Recorder stopped before 6 seconds",ScreenRecordingService.active);
   // Capture runs offline, but allow the app shell to navigate to the editor route
   // before blocking network again. The MP4 itself is served from local app storage.
   scenario.onActivity(a->a.web.getSettings().setBlockNetworkLoads(false));
   String name=stopNativeRecording(scenario,context);String id=name.substring(0,name.length()-4);
   scenario.onActivity(a->a.web.getSettings().setBlockNetworkLoads(true));
   long duration=nativeVideoDurationMs(context,name);
   assertTrue("Native video shorter than 5 seconds",duration>=5000);
   boolean imported=false;
   for(int n=0;n<100;n++){
    String state=js(scenario,"(()=>{const d=document.querySelector('.preview-workspace'),v=d?.querySelector('video'),h=d?.querySelector('#preview-heading');return !!d&&!!v&&!!h&&h.textContent.includes('ScreenNote native recording')&&v.src.startsWith('blob:')})()");
    if("true".equals(state)){imported=true;break;}Thread.sleep(200);
   }
   String importDiagnostics=js(scenario,"JSON.stringify({href:location.href,title:document.title,body:document.body.innerText.slice(0,1200),preview:!!document.querySelector('.preview-workspace'),video:!!document.querySelector('.preview-workspace video')})");
   System.out.println("NATIVE_IMPORT_DIAGNOSTICS "+importDiagnostics);
   assertTrue("Native recording was not imported into the private preview/editor workflow: "+importDiagnostics,imported);
   String preview=js(scenario,"(()=>{const d=document.querySelector('.preview-workspace'),v=d?.querySelector('video');return String(!!d)+' '+String(!!v)+' '+String(v?.src.startsWith('blob:'))})()");
   assertEquals("Native file must be imported as a playable local preview source", "true true true", new org.json.JSONTokener(preview).nextValue().toString().replace("\\",""));
   System.out.println("NATIVE_PREVIEW_SOURCE "+preview+" nativeDurationMs="+duration);
   js(scenario,"window.__nf=null;fetch('/__native_recordings/"+id+"').then(async r=>{window.__nf=String(r.ok)+' '+r.headers.get('content-type')+' '+String((await r.blob()).size)}).catch(e=>{window.__nf='fetch failed '+e})");
   String served="pending";for(int n=0;n<50;n++){served=js(scenario,"window.__nf||'pending'");if(served.startsWith("\""))served=served.substring(1,served.length()-1);if(!"pending".equals(served))break;Thread.sleep(200);}
   System.out.println("NATIVE_IMPORT_FETCH "+served);
   File recorded=new File(new File(context.getFilesDir(),"recordings"),name);
   assertTrue("Native recording not served byte-identically: "+served+" file="+recorded.length(), served.startsWith("true video/mp4 ")&&served.endsWith(" "+recorded.length()));
   assertEquals("false",js(scenario,"document.documentElement.scrollWidth>innerWidth+2"));saveScreenshot(scenario,context,"native-recording-import");
  }finally{context.startService(new Intent(context,ScreenRecordingService.class).setAction(ScreenRecordingService.STOP));}
 }

}

package org.homeruntime.tv;

import android.app.*;
import android.content.*;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.Set;
import org.json.JSONObject;

public final class TvExtras extends Service {
    private static final String PERMISSION="org.homeruntime.tv.permission.OPEN_LOCAL_HOME";
    private static final String PANEL="org.homeruntime.tv.TV_PANEL";
    private static final String CHANNEL="tv_home";
    private static SharedPreferences prefs(Context c){ return c.getSharedPreferences("connection",MODE_PRIVATE); }
    private static String key(Context c){return "tv_overlay_"+HomeConnection.scope(prefs(c));}
    private static boolean active(Context c){
        return prefs(c).getBoolean(key(c),false) && Settings.canDrawOverlays(c) && prefs(c).contains("url");
    }
    static void resume(Context c){
        if (active(c)) {
            try { c.startForegroundService(new Intent(c,TvExtras.class)); }
            catch(RuntimeException ignored) { }
        } else c.stopService(new Intent(c,TvExtras.class));
    }
    public static final class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent i){ if((Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) && active(c)) resume(c); }
    }
    static void options(Activity c){
        var dialog=new Dialog(c);
        var panel=new NordicPanel(c,R.string.tv_extras,true,false).settingsLayout();
        panel.status().setText(R.string.tv_explain);
        boolean enabled=prefs(c).getBoolean(key(c),false);
        panel.primaryAction(enabled?R.string.tv_disable:R.string.tv_enable,v -> {
            prefs(c).edit().putBoolean(key(c),!enabled).apply();
            dialog.dismiss();
            if (!enabled && !Settings.canDrawOverlays(c)) permission(c);
            else resume(c);
        });
        if (!Settings.canDrawOverlays(c)) panel.action(R.string.tv_permission,v -> permission(c));
        panel.action(R.string.close,v -> dialog.dismiss());
        panel.showCompactDialog(dialog);
    }
    private static void permission(Activity c){
        try { c.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+c.getPackageName()))); }
        catch(RuntimeException ex){ c.startActivity(new Intent(Settings.ACTION_SETTINGS)); }
    }
    static void weather(Context c,HomeAssistant.Weather w){
        if(w==null || w.condition()==null) return;
        sendSky(c,w.condition());
    }
    private static void sendSky(Context c,String s){
        if("unavailable".equals(s)||"unknown".equals(s)||s.isEmpty())return;
        String sky=s.contains("snow")?"snow":s.contains("rain")||s.contains("pour")||s.contains("lightning")?"rain":
                s.contains("cloud")||s.contains("fog")?"cloud":"clear";
        c.sendBroadcast(new Intent("org.homeruntime.tv.SKY").setComponent(new ComponentName("com.gathin.tvhome","com.gathin.tvhome.HogarSky"))
                .putExtra("sky",sky),PERMISSION);
    }

    private final Handler main=new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService io=java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile okhttp3.WebSocket socket;
    private volatile int generation;
    private volatile String scope;
    private View drawer,banner;
    private WindowManager windows;
    private int retry=2000;
    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if (!valid()) return;
            if (isOrderedBroadcast()) setResultCode(Activity.RESULT_OK);
            if(drawer!=null) closeDrawer(); else showDrawer();
        }
    };
    private boolean valid(){return scope!=null && scope.equals(key(this)) && active(this);}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();
        windows=getSystemService(WindowManager.class);
        var manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,getString(R.string.tv_extras),NotificationManager.IMPORTANCE_LOW));
        startForeground(781,new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.app_icon)
                .setContentTitle(getString(R.string.tv_extras)).setOngoing(true).build());
        var filter=new IntentFilter(PANEL);
        androidx.core.content.ContextCompat.registerReceiver(this,receiver,filter,PERMISSION,main,androidx.core.content.ContextCompat.RECEIVER_EXPORTED);
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if (!active(this)){ stopSelf();return START_NOT_STICKY; }
        if(!key(this).equals(scope)){
            closeDrawer();closeBanner();
            scope=key(this);
            connect();
        }
        return START_STICKY;
    }
    private HomeAssistant open() throws Exception {
        var p=prefs(this);
        String url=p.getString("url","");
        var state=TvRuntime.read(this,url);
        if(state.starting() || !valid())throw new java.io.IOException();
        if(state.port()!=0 && url.equals(p.getString("url",""))) {
            p.edit().putString("scope_local_url",p.getString("scope_local_url",url))
                    .putInt("local_port",state.port()).putString("url","http://127.0.0.1:"+state.port()).apply();
        }
        return HomeConnection.open(p);
    }
    private void connect(){
        if(!valid()){stopSelf();return;}
        int epoch=++generation;
        if(socket!=null) socket.cancel();
        io.execute(() -> {
            try {
                var client=open();
                client.refreshRooms();
                var ws=client.watchTv(event -> {
                    if(epoch!=generation || event==null)return;
                    var delta=event.optJSONObject("data");
                    if(delta!=null && delta.optString("entity_id").startsWith("weather.")
                            && !client.roomRegistry().hidden().contains(delta.optString("entity_id"))){
                        var next=delta.optJSONObject("new_state");
                        if(next!=null && valid()) sendSky(this,next.optString("state"));
                        return;
                    }
                    int alert=client.tvAlert(event,prefs(this).getStringSet("hidden_dashboard_tiles",Set.of()));
                    if(alert!=0)main.post(() -> { if(epoch==generation && valid()) showBanner(alert); });
                },()->main.post(()->{if(epoch==generation)retry=2000;}),()->retry(epoch));
                socket=ws;
                if(epoch!=generation)ws.cancel();
            }catch(Exception ex){retry(epoch);}
        });
    }
    private void retry(int epoch){
        main.post(()->{
            if(epoch!=generation)return;
            generation++;
            main.postDelayed(this::connect,retry);
            retry=Math.min(60000,retry*2);
        });
    }
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private WindowManager.LayoutParams params(int width,int height,int gravity,boolean passive){
        var p=new WindowManager.LayoutParams(width,height,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | (passive?WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE:0),
                PixelFormat.TRANSLUCENT);
        p.gravity=gravity;p.x=dp(18);p.y=passive?dp(18):0;return p;
    }
    private void decorate(View view){
        var bg=new GradientDrawable();bg.setColor(0xf821354e);bg.setCornerRadius(dp(20));view.setBackground(bg);
        view.setPadding(dp(18),dp(12),dp(18),dp(12));
    }
    private TextView line(String text){
        var v=new TextView(this);v.setTextColor(android.graphics.Color.WHITE);v.setTextSize(16);v.setText(text);v.setPadding(0,dp(6),0,dp(6));return v;
    }
    private void showBanner(int message){
        closeBanner();
        var v=line(getString(message));decorate(v);
        try{windows.addView(v,params(-2,-2,Gravity.TOP|Gravity.END,true));banner=v;}
        catch(RuntimeException ignored){return;}
        main.postDelayed(()->{if(banner==v)closeBanner();},8500);
    }
    private void closeBanner(){if(banner!=null){windows.removeView(banner);banner=null;}}
    private void closeDrawer(){if(drawer!=null){windows.removeView(drawer);drawer=null;}}
    private String lightText(String name,String state){
        return name+" · "+("on".equals(state)?getString(R.string.home_device_on):
                "off".equals(state)?getString(R.string.home_device_off):state);
    }
    private void showDrawer(){
        var view=new ScrollView(this){
            @Override public boolean dispatchKeyEvent(KeyEvent e){
                if(e.getKeyCode()!=KeyEvent.KEYCODE_BACK)return super.dispatchKeyEvent(e);
                if(e.getAction()==KeyEvent.ACTION_UP)closeDrawer();
                return true;
            }
        };
        var body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);decorate(view);view.addView(body);
        var close=new Button(this);close.setText(R.string.close);close.setOnClickListener(v->closeDrawer());body.addView(close);
        var status=line(getString(R.string.checking));body.addView(status);
        try{windows.addView(view,params(dp(308),-2,Gravity.CENTER_VERTICAL|Gravity.END,false));drawer=view;close.requestFocus();}
        catch(RuntimeException ignored){return;}
        io.execute(()->{
            try{
                var client=open();
                client.refreshRooms();
                var data=client.snapshot();
                main.post(()->{
                    if(view!=drawer || !valid())return;
                    weather(this,data.weather());
                    var p=prefs(this);
                    var hidden=p.getStringSet("hidden_dashboard_tiles",Set.of());
                    var sensors=p.getStringSet("quick_sensors_"+HomeConnection.scope(p),Set.of());
                    var favorites=p.getStringSet("favorite_devices",Set.of());
                    for(var s:data.sensors())if(sensors.contains(s.id())&&!hidden.contains(s.id()))
                        body.addView(line(s.label()+" · "+java.text.NumberFormat.getInstance().format(s.value())+" "+s.unit()));
                    for(var d:data.devices())if(favorites.contains(d.id())&&!hidden.contains(d.id()))
                        if(d.id().startsWith("light.") && !d.unavailable()){
                            var toggle=new Button(this);
                            toggle.setText(lightText(d.label(),d.state()));
                            toggle.setOnClickListener(v -> {
                                toggle.setEnabled(false);
                                io.execute(()->{
                                    try {
                                        if(!valid())return;
                                        String next=client.toggle(d.id());
                                        main.post(()->toggle.setText(lightText(d.label(),next)));
                                    } catch(Exception ex){main.post(()->toggle.setText(R.string.device_update_failed));}
                                    finally {main.post(()->toggle.setEnabled(true));}
                                });
                            });
                            body.addView(toggle);
                        } else body.addView(line(lightText(d.label(),d.state())));
                    status.setText(body.getChildCount()==2?R.string.home_favorites_empty:R.string.app_name);
                });
            }catch(Exception e){main.post(()->{if(view==drawer)status.setText(R.string.home_connection_failed);});}
        });
    }
    @Override public void onDestroy(){
        scope=null;generation++;if(socket!=null)socket.cancel();io.shutdownNow();
        main.removeCallbacksAndMessages(null);unregisterReceiver(receiver);closeDrawer();closeBanner();super.onDestroy();
    }
}

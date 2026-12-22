package com.nfsu2.androidevolved;

import android.app.NativeActivity;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.content.Intent;
import android.net.Uri;
import android.Manifest;
import android.content.pm.PackageManager;
import android.widget.Toast;
import android.widget.TextView;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;
import android.graphics.Color;
import android.widget.LinearLayout;
import android.widget.EditText;
import android.widget.CheckBox;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.util.DisplayMetrics;

/** The game: a NativeActivity that reads the game prepared by the launcher (GameFiles). */
public final class GameActivity extends NativeActivity {
    static { System.loadLibrary("nfsu2_android"); }
    private boolean requested;
    private boolean foreground;
    private TextView status;
    private PopupWindow statusWindow;
    private PopupWindow controlsWindow;
    private RacingControlsView touchControls;
    private boolean statusHidden;
    private Runnable statusHideTask;
    private static native void nativeKey(int scan, boolean down);
    private static native boolean nativeDrivingControls();
    private static native boolean nativeGamepadUsed();
    private static native String nativeTakeNotice();
    private final boolean[] touchKeys=new boolean[256],sentKeys=new boolean[256];
    private boolean tiltLeft,tiltRight,tiltEnabled,tiltCalibrate=true;
    private float tiltFiltered,tiltNeutral,tiltSensitivity=1;
    private boolean tiltInvert;
    private android.hardware.SensorManager tiltSensors;
    private android.hardware.Sensor tiltSensor;
    private final android.hardware.SensorEventListener tiltListener=new android.hardware.SensorEventListener() {
        @Override public void onAccuracyChanged(android.hardware.Sensor sensor,int accuracy) {}
        @Override public void onSensorChanged(android.hardware.SensorEvent event) {
            int rotation=getWindowManager().getDefaultDisplay().getRotation();
            float horizontal=rotation==android.view.Surface.ROTATION_90?-event.values[1]:
                    rotation==android.view.Surface.ROTATION_270?event.values[1]:event.values[0];
            if(tiltCalibrate) {tiltNeutral=horizontal;tiltFiltered=horizontal;tiltCalibrate=false;}
            tiltFiltered+=.2f*(horizontal-tiltFiltered);
            float turn=(tiltFiltered-tiltNeutral)*tiltSensitivity*(tiltInvert?-1:1);
            if(!foreground||!hasWindowFocus()||!tiltEnabled||touchControls==null||!touchControls.isDriving()) {setTiltKeys(false,false);return;}
            setTiltKeys(turn<-(tiltLeft?.5f:.8f),turn>(tiltRight?.5f:.8f));
        }
    };
    private void sendCombinedKey(int scan) {
        boolean held=touchKeys[scan]||(scan==0xcb&&tiltLeft)||(scan==0xcd&&tiltRight);
        if(sentKeys[scan]!=held) {sentKeys[scan]=held;nativeKey(scan,held);}
    }
    private void setTouchKey(int scan,boolean down) {touchKeys[scan]=down;sendCombinedKey(scan);}
    private void setTiltKeys(boolean left,boolean right) {tiltLeft=left;tiltRight=right;sendCombinedKey(0xcb);sendCombinedKey(0xcd);}
    private void updateTiltSensor() {
        if(tiltSensors==null)return;tiltSensors.unregisterListener(tiltListener);setTiltKeys(false,false);
        if(foreground&&tiltEnabled&&tiltSensor!=null) {
            tiltCalibrate=true;tiltSensors.registerListener(tiltListener,tiltSensor,android.hardware.SensorManager.SENSOR_DELAY_GAME);
        }
    }
    private void showTiltOptions() {
        if(tiltSensor==null) {Toast.makeText(this,R.string.tilt_no_sensor,Toast.LENGTH_LONG).show();return;}
        android.content.SharedPreferences options=getSharedPreferences("touch_layouts_v1",MODE_PRIVATE);
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(24),dp(8),dp(24),dp(8));
        CheckBox enabled=new CheckBox(this);enabled.setText(R.string.tilt_enable);enabled.setChecked(tiltEnabled);form.addView(enabled);
        CheckBox invert=new CheckBox(this);invert.setText(R.string.tilt_invert);invert.setChecked(tiltInvert);form.addView(invert);
        TextView label=new TextView(this);label.setText(getString(R.string.tilt_sensitivity,String.valueOf(tiltSensitivity)));form.addView(label);
        android.widget.SeekBar sensitivity=new android.widget.SeekBar(this);sensitivity.setMax(30);sensitivity.setProgress(Math.round(tiltSensitivity*10)-10);form.addView(sensitivity);
        sensitivity.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(android.widget.SeekBar bar) {}public void onStopTrackingTouch(android.widget.SeekBar bar) {}
            public void onProgressChanged(android.widget.SeekBar bar,int progress,boolean user) {label.setText(getString(R.string.tilt_sensitivity,String.valueOf((progress+10)/10f)));}
        });
        TextView help=new TextView(this);help.setText(R.string.tilt_help);form.addView(help);
        new AlertDialog.Builder(this).setTitle(R.string.tilt_title).setView(form)
                .setPositiveButton(R.string.tilt_apply,(dialog,which)->{
                    tiltEnabled=enabled.isChecked();tiltInvert=invert.isChecked();tiltSensitivity=(sensitivity.getProgress()+10)/10f;
                    options.edit().putBoolean("tilt.enabled",tiltEnabled).putBoolean("tilt.invert",tiltInvert).putFloat("tilt.sensitivity",tiltSensitivity).apply();
                    updateTiltSensor();
                }).setNegativeButton(R.string.cancel,null).show();
    }
    private android.hardware.input.InputManager inputManager;
    private final android.hardware.input.InputManager.InputDeviceListener gamepadListener=new android.hardware.input.InputManager.InputDeviceListener() {
        @Override public void onInputDeviceAdded(int id) {updateGamepads();}
        @Override public void onInputDeviceRemoved(int id) {updateGamepads();}
        @Override public void onInputDeviceChanged(int id) {updateGamepads();}
    };
    /**
     * Physical gamepads (Bluetooth or USB) drive the game; the touch layer hides while one is connected.
     * Only external devices count: built-in sensors and side keys of several MediaTek phones report
     * themselves as joysticks with X/Y axes, and their resting value used to steer the car by itself.
     * Pads in "keyboard" mode report only KEYBOARD but still have gamepad buttons.
     */
    private void updateGamepads() {
        boolean connected=false;
        java.util.ArrayList<Integer> accepted=new java.util.ArrayList<>();
        StringBuilder seen=new StringBuilder();
        for(int id:android.view.InputDevice.getDeviceIds()) {
            android.view.InputDevice device=android.view.InputDevice.getDevice(id);
            if(device==null||device.isVirtual())continue;
            int sources=device.getSources();
            boolean buttons=(sources&android.view.InputDevice.SOURCE_GAMEPAD)==android.view.InputDevice.SOURCE_GAMEPAD;
            // Some fingerprint sensors advertise JOYSTICK with only a Z axis.
            boolean stick=(sources&android.view.InputDevice.SOURCE_JOYSTICK)==android.view.InputDevice.SOURCE_JOYSTICK&&
                    device.getMotionRange(android.view.MotionEvent.AXIS_X)!=null&&
                    device.getMotionRange(android.view.MotionEvent.AXIS_Y)!=null;
            boolean keys=(sources&android.view.InputDevice.SOURCE_KEYBOARD)==android.view.InputDevice.SOURCE_KEYBOARD&&
                    device.getKeyboardType()!=android.view.InputDevice.KEYBOARD_TYPE_ALPHABETIC&&
                    device.hasKeys(android.view.KeyEvent.KEYCODE_BUTTON_A)[0];
            boolean pad=device.isExternal()&&(buttons||stick||keys);
            seen.append(seen.length()==0?"":"; ").append(device.getName()).append(" [").append(Integer.toHexString(sources))
                    .append(device.isExternal()?" external":" internal").append(pad?" pad":"").append(']');
            if(pad){connected=true;accepted.add(id);}
        }
        android.util.Log.i("NFS","Input devices: "+seen);
        // Only these devices may move the guest's stick or press its keys.
        int[] ids=new int[accepted.size()];for(int i=0;i<ids.length;++i)ids[i]=accepted.get(i);
        nativeGamepadDevices(ids);
        if(touchControls!=null)touchControls.setGamepadConnected(connected);
        nativeGamepadConnected(connected);
    }
    private final Runnable updateControlMode = new Runnable() {
        @Override public void run() {
            if(!foreground||touchControls==null)return;
            touchControls.setGameMode(nativeDrivingControls());
            // Playing on with the pad after a touch revealed the controls hides them again.
            if(nativeGamepadUsed())touchControls.gamepadUsed();
            if("server.dll".equals(nativeTakeNotice()))showNotice(getString(R.string.lan_title),getString(R.string.lan_server_dll));
            if(++messageTicks%4==0)showGameMessages(null);
            touchControls.postDelayed(this,250);
        }
    };
    private void showNotice(String title,String text){
        new android.app.AlertDialog.Builder(this,android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title).setMessage(text).setPositiveButton(R.string.ok,null).show();
    }
    private static native void nativeTypeText(String value, boolean replace);
    private static native void nativePointer(float x, float y, int phase);
    private static native void nativeGameRoot(String folder);
    private static native float[] nativeReading();
    private static native void nativeLanguage(String language);
    private static native void nativeResolution(int width, int height);
    private static native void nativeFrameLimit(int framesPerSecond);
    private static native void nativeWidescreen(boolean enabled);
    private static native void nativeMods(boolean enabled);
    private static native void nativeOnlineServer(String host);
    private static native void nativeGamepadConnected(boolean connected);
    private static native void nativeGamepadDevices(int[] ids);
    private static native void nativeMinimapTop(boolean top);
    private static native void nativeBackBuffers(int count);
    private static native void nativeCpuTextures(boolean enabled);
    private static native void nativeGpuDriver(String hooks, String temp, String directory, String library);
    private void showFrameLimitOptions() {
        GameOptions.Option option=GameOptions.find(GameOptions.FPS);
        String saved=GameOptions.get(this,GameOptions.FPS);int selected=0;
        for(int i=0;i<option.values.length;i++)if(option.values[i].equals(saved))selected=i;
        new AlertDialog.Builder(this).setTitle(option.title(this))
                .setSingleChoiceItems(option.labels(this),selected,(dialog,which)->{
                    GameOptions.set(this,GameOptions.FPS,option.values[which]);
                    nativeFrameLimit(Integer.parseInt(option.values[which]));dialog.dismiss();
                }).setNegativeButton(R.string.cancel,null).show();
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void showTextInput() {
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint(R.string.text_hint);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD |
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        CheckBox replace = new CheckBox(this);
        replace.setText(R.string.text_replace);replace.setChecked(true);
        LinearLayout form = new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), 0, dp(20), 0);form.addView(name);form.addView(replace);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.text_title)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.text_write, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            String value = name.getText().toString();
            if (value.isEmpty() || !value.matches("[A-Za-z0-9 .,=/;_+?:!@#$%&*()-]{1,40}")) {
                name.setError(getString(R.string.text_invalid));
                return;
            }
            nativeTypeText(value, replace.isChecked());
            dialog.dismiss();
        }));
        dialog.show();
        name.requestFocus();
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }
    @Override protected void onCreate(Bundle saved) {
        // Before the native thread starts: it reads the game from here.
        nativeGameRoot(GameFiles.root(this).getAbsolutePath());
        super.onCreate(saved);
        inputManager=(android.hardware.input.InputManager)getSystemService(INPUT_SERVICE);
        tiltSensors=(android.hardware.SensorManager)getSystemService(SENSOR_SERVICE);
        tiltSensor=tiltSensors==null?null:tiltSensors.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
        android.content.SharedPreferences options=getSharedPreferences("touch_layouts_v1",MODE_PRIVATE);
        tiltEnabled=options.getBoolean("tilt.enabled",false);tiltInvert=options.getBoolean("tilt.invert",false);
        tiltSensitivity=options.getFloat("tilt.sensitivity",1);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        android.view.Display display=getWindowManager().getDefaultDisplay();
        android.view.Display.Mode current=display.getMode();float refresh=60;
        for(android.view.Display.Mode mode:display.getSupportedModes())
            if(mode.getPhysicalWidth()==current.getPhysicalWidth()&&mode.getPhysicalHeight()==current.getPhysicalHeight())
                refresh=Math.max(refresh,mode.getRefreshRate());
        android.view.WindowManager.LayoutParams windowParams=getWindow().getAttributes();
        windowParams.preferredRefreshRate=Math.min(120,refresh);getWindow().setAttributes(windowParams);
        // Launcher options travel as extras; a direct start (adb, recents) falls back to the saved ones.
        Intent launch = getIntent();
        int[] size = GameOptions.renderSize(this);
        nativeResolution(launch.getIntExtra("renderWidth", size[0]), launch.getIntExtra("renderHeight", size[1]));
        String language = launch.getStringExtra("language");
        nativeLanguage(language != null ? language : GameOptions.language(this));
        nativeFrameLimit(launch.getIntExtra("frameCap", Integer.parseInt(GameOptions.get(this, GameOptions.FPS))));
        nativeWidescreen(launch.getBooleanExtra("widescreen", GameOptions.get(this, GameOptions.WIDESCREEN).equals("on")));
        nativeMods(launch.getBooleanExtra("mods", GameOptions.get(this, GameOptions.MODS).equals("on")));
        String server = launch.getStringExtra("onlineServer");
        nativeOnlineServer(GameOptions.validServer(server) ? server : GameOptions.onlineServer(this));
        nativeMinimapTop(launch.getBooleanExtra("minimapTop", GameOptions.get(this, GameOptions.MINIMAP).equals("top")));
        nativeBackBuffers(launch.getIntExtra("backBuffers", Integer.parseInt(GameOptions.get(this, GameOptions.LATENCY))));
        nativeCpuTextures(launch.getBooleanExtra("cpuTextures", GameOptions.get(this, GameOptions.TEXTURES).equals("cpu")));
        String[] loader = launch.getStringArrayExtra("driverLoader");
        if (loader == null || loader.length != 4) loader = GpuDrivers.loaderArguments(this);
        nativeGpuDriver(loader[0], loader[1], loader[2], loader[3]);
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setBackgroundColor(0xb0000000);
        status.setTextSize(18);
        status.setPadding(24, 16, 24, 16);
        status.setText(getString(R.string.app_label) + "\n…");
        // NativeActivity gives its main window surface to Vulkan; use a separate
        // non-interactive popup surface for the diagnostic text.
        statusWindow = new PopupWindow(status, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, false);
        statusWindow.setTouchable(false);
        touchControls = new RacingControlsView(this, this::setTouchKey, this::showTextInput,this::showTiltOptions,this::showFrameLimitOptions);
        touchControls.setPointer(GameActivity::nativePointer);
        controlsWindow = new PopupWindow(touchControls, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, false);
        controlsWindow.setClippingEnabled(false);
        addMeter(GameOptions.get(this, GameOptions.METER));
    }

    // ---- Performance meter: the design chosen in the launcher, one reading a second (performance_meter.h) ----
    private PopupWindow meterWindow;
    private MeterView meter;
    private MeterPlacement meterPlace;
    private int meterX, meterY;
    private MeterReading.Source meterSource;
    private final android.os.Handler meterHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable meterTick = new Runnable() {
        @Override public void run() {
            if (!foreground || meter == null) return;
            meterHandler.postDelayed(this, 250);
            if (meterSource == null) meterSource = new MeterReading.Source(GameActivity.this, GpuDrivers.selected(GameActivity.this) == null ? null : GpuDrivers.selected(GameActivity.this).name);
            MeterReading reading = meterSource.next(nativeReading());
            if (reading == null) return;
            moveMeter();
            meter.show(reading);
        }
    };
    private void addMeter(String design) {
        if (MeterView.OFF.equals(design)) return;
        meter = MeterView.create(this, design);
        meterPlace = GameOptions.meterPlacement(this);
        if (meter instanceof MeterLine) ((MeterLine) meter).putAtBottom(meterPlace.atBottom());
        meterWindow = new PopupWindow(meter, meterPlace.line ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, false);
        meterWindow.setTouchable(false);
        meterWindow.setClippingEnabled(false);
    }
    private void showMeter() {
        if (meterWindow == null || meterWindow.isShowing()) return;
        meterCorner();
        meterWindow.showAtLocation(getWindow().getDecorView(), Gravity.TOP | Gravity.LEFT, meterX, meterY);
        logMeter();
        meterHandler.removeCallbacks(meterTick);
        meterHandler.post(meterTick);
    }
    /** Works out where the meter goes now (meterX, meterY): its place, clear of the touch controls that are shown. It takes
     *  no touches (setTouchable(false)): the game and the controls get every one. */
    private void meterCorner() {
        View screen = getWindow().getDecorView();
        meter.measure(View.MeasureSpec.makeMeasureSpec(screen.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        java.util.List<float[]> controls = touchControls == null ? java.util.Collections.<float[]>emptyList() : touchControls.shownAreas();
        float[] at = meterPlace.where(screen, meter.getMeasuredWidth(), meter.getMeasuredHeight(), controls);
        meterX = Math.round(at[0]);
        meterY = Math.round(at[1]);
    }
    private void moveMeter() {
        int x = meterX, y = meterY;
        meterCorner();
        // the popup window itself moves (its view is never translated, so it is not drawn clipped)
        if ((x != meterX || y != meterY) && meterWindow.isShowing()) {
            meterWindow.update(meterX, meterY, -1, -1);
            logMeter();
        }
    }
    private void logMeter() {
        View screen = getWindow().getDecorView();
        android.util.Log.i("Meter", "meter: " + GameOptions.get(this, GameOptions.METER) + " at place " + meterPlace.name + " "
                + meterPlace.spot() + ", " + meter.getMeasuredWidth() + "x" + meter.getMeasuredHeight() + " at " + meterX + "," + meterY
                + " on " + screen.getWidth() + "x" + screen.getHeight());
    }
    public void setStatus(String message) {
        runOnUiThread(() -> {
            if (handleEnd(message)) return;
            if (statusHideTask != null) status.removeCallbacks(statusHideTask);
            if (message.contains("Ejecutando entrada CRT")) {
                status.setText(getString(R.string.app_label) + "\n" + message);
                statusHideTask = () -> {statusHidden=true;if(statusWindow.isShowing())statusWindow.dismiss();};
                status.postDelayed(statusHideTask, 8000);
            } else {
                statusHidden=false;
                status.setText(getString(R.string.app_label) + "\n" + message);
                if (!statusWindow.isShowing() && hasWindowFocus())
                    statusWindow.showAtLocation(getWindow().getDecorView(), Gravity.TOP | Gravity.START, 0, 0);
            }
        });
    }
    // ---- How a session ends: never a black screen or a closed game without a word ----------------------
    private boolean endShown;
    private int messageTicks;
    private long gameLogOffset;
    private android.app.AlertDialog gameMessages;
    private final java.util.Set<String> shownMessages = new java.util.HashSet<>();
    // game.log lines carry "MM-dd HH:mm:ss.SSS": older ones are the previous session's, before the native side renames it.
    private final String sessionStart = new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.ROOT)
            .format(new java.util.Date(System.currentTimeMillis() - 2000));

    /**
     * The native side's status (main.cpp): "Game data: …\nVulkan 1.1: presenting\n<guest status>" while it runs,
     * or the bare text of the error it stopped on. The game quitting by itself (ExitProcess, or its entry returning)
     * goes back to the launcher; anything else that stops it is said in a dialog. True when the session ended.
     */
    private boolean handleEnd(String message) {
        if (!message.startsWith("Game data: ")) { showFailure(startProblem(message), message); return true; }
        int first = message.indexOf('\n'), second = first < 0 ? -1 : message.indexOf('\n', first + 1);
        String guest = second < 0 ? "" : message.substring(second + 1);
        if (guest.startsWith("Entrada guest terminada")) { quitToLauncher(); return true; }
        if (!guest.startsWith("Arranque guest detenido: ")) return false;
        String why = guest.substring("Arranque guest detenido: ".length());
        if (why.contains("ExitProcess(")) quitToLauncher();
        else showFailure(getString(R.string.game_stopped), why);
        return true;
    }

    /** The error main.cpp stopped on before the game ran, in the player's words. */
    private String startProblem(String error) {
        if (error.contains("SPEED2.EXE does not match")) return getString(R.string.game_bad_exe);
        if (error.contains("SPEED2.EXE")) return getString(R.string.game_missing_exe);
        int folder = error.indexOf("game directory: ");
        if (folder >= 0) {
            String path = error.substring(folder + "game directory: ".length());
            return getString(R.string.game_missing_folder, path.substring(path.lastIndexOf('/') + 1));
        }
        if (error.startsWith("No se pudo cargar el driver Vulkan")) return getString(R.string.game_driver_load);
        if (error.contains("Vulkan") || error.startsWith("vk") || error.startsWith("Surface")) return getString(R.string.game_vulkan_failed);
        return getString(R.string.game_start_failed);
    }

    private void showFailure(String text, String detail) {
        android.util.Log.e("NFSU2", "Session ended: " + detail);
        if (endShown) return;
        endShown = true;
        if (statusWindow != null) statusWindow.dismiss();
        String cause = Diagnostics.crashCause(this);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.game_failed_title)
                .setMessage(text + (cause == null ? "" : "\n\n" + cause) + "\n\n" + getString(R.string.game_detail, detail))
                .setCancelable(false)
                .setPositiveButton(R.string.back_to_launcher, (dialog, which) -> finish())
                .show();
    }

    /** The game quit by itself: back to the launcher, after any message it showed on its way out. */
    private void quitToLauncher() {
        if (endShown) return;
        endShown = true;
        if (gameMessages != null && gameMessages.isShowing()) { gameMessages.setOnDismissListener(dialog -> finish()); return; }
        if (!showGameMessages(this::finish)) finish();
    }

    /** Shows the boxes the game opened (MessageBoxA, which Windows would show) that were not shown yet; false if none. */
    private boolean showGameMessages(Runnable then) {
        if (gameMessages != null && gameMessages.isShowing()) return true;
        java.util.List<String> found = newGameMessages();
        if (found.isEmpty()) return false;
        gameMessages = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.game_message_title).setMessage(String.join("\n\n", found))
                .setPositiveButton(R.string.ok, null)
                .setOnDismissListener(dialog -> { if (then != null) then.run(); })
                .show();
        return true;
    }

    /** New "Guest MessageBoxA" lines of this session in files/game.log (guest_kernel.inc logs each box there). */
    private java.util.List<String> newGameMessages() {
        java.util.List<String> found = new java.util.ArrayList<>();
        java.io.File log = new java.io.File(getFilesDir(), "game.log");
        long length = log.length();
        if (length < gameLogOffset) gameLogOffset = 0;  // a new log (the native side rotates it at 8 MB)
        try (java.io.RandomAccessFile input = new java.io.RandomAccessFile(log, "r")) {
            while (gameLogOffset < length) {
                byte[] data = new byte[(int) Math.min(length - gameLogOffset, 1 << 20)];
                input.seek(gameLogOffset);
                input.readFully(data);
                int end = data.length;
                while (end > 0 && data[end - 1] != '\n') end--;
                if (end == 0) { if (data.length < (1 << 20)) break; end = data.length; }  // a line still being written
                gameLogOffset += end;
                for (String line : new String(data, 0, end, java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                    int at = line.indexOf("Guest MessageBoxA from ");
                    if (at < 0 || line.length() < 18 || line.substring(0, 18).compareTo(sessionStart) < 0) continue;
                    String text = line.substring(line.indexOf(": ", at) + 2).trim();
                    if (shownMessages.add(text)) found.add(text);
                }
            }
        } catch (java.io.IOException error) {
            // No log yet, or unreadable: the boxes still go in the report (Diagnostics reads the same file).
            if (log.exists()) android.util.Log.w("NFSU2", "Cannot read game.log for the game's messages", error);
        }
        return found;
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if(!focused) {
            if(touchControls!=null)touchControls.releaseAll();
            setTiltKeys(false,false);
            if(controlsWindow!=null)controlsWindow.dismiss();
        }
        if(focused){
            if(Build.VERSION.SDK_INT>=30){
                android.view.WindowInsetsController insets=getWindow().getInsetsController();
                if(insets!=null){insets.hide(android.view.WindowInsets.Type.systemBars());
                    insets.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);}
            }else getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN |
                    android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
        if (focused && foreground && statusWindow != null && !statusHidden && !statusWindow.isShowing()) {
            statusWindow.showAtLocation(getWindow().getDecorView(), Gravity.TOP | Gravity.START, 0, 0);
        }
        if (focused && foreground && controlsWindow != null && !controlsWindow.isShowing()) {
            controlsWindow.showAtLocation(getWindow().getDecorView(), Gravity.TOP | Gravity.START, 0, 0);
        }
        if (focused && foreground) showMeter();
    }
    // LAN games announce and discover themselves with UDP broadcasts on port 9999;
    // without this lock many devices drop incoming Wi-Fi broadcasts to save power.
    private android.net.wifi.WifiManager.MulticastLock lanBroadcasts;
    private void holdLanBroadcasts(boolean hold) {
        if (lanBroadcasts == null) {
            android.net.wifi.WifiManager wifi = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wifi == null) return;
            lanBroadcasts = wifi.createMulticastLock("nfsu2-lan");
            lanBroadcasts.setReferenceCounted(false);
        }
        if (hold) lanBroadcasts.acquire(); else lanBroadcasts.release();
    }
    // After 3 minutes in the game (time in the foreground), once per launch:
    // the official developer channel.
    private long creditLeftMs=180000,creditSinceMs;
    private final Runnable creditToast=()->{creditLeftMs=0;Toast.makeText(this,"yt: daniel54bhp",Toast.LENGTH_LONG).show();};
    private final android.os.Handler creditHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    @Override protected void onPause() {
        foreground=false;
        if(creditLeftMs>0){creditHandler.removeCallbacks(creditToast);creditLeftMs=Math.max(1,creditLeftMs-(android.os.SystemClock.uptimeMillis()-creditSinceMs));}
        holdLanBroadcasts(false);
        updateTiltSensor();
        if(inputManager!=null)inputManager.unregisterInputDeviceListener(gamepadListener);
        if (statusWindow != null) statusWindow.dismiss();
        if (touchControls != null) {touchControls.removeCallbacks(updateControlMode);touchControls.releaseAll();}
        if (controlsWindow != null) controlsWindow.dismiss();
        if (meterWindow != null) meterWindow.dismiss();
        meterHandler.removeCallbacks(meterTick);
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        foreground=true;
        if(creditLeftMs>0){creditSinceMs=android.os.SystemClock.uptimeMillis();creditHandler.postDelayed(creditToast,creditLeftMs);}
        holdLanBroadcasts(true);
        updateTiltSensor();
        if(inputManager!=null){inputManager.registerInputDeviceListener(gamepadListener,null);updateGamepads();}
        if(touchControls!=null) {touchControls.removeCallbacks(updateControlMode);touchControls.post(updateControlMode);}
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        // NativeActivity may stay resumed when a runtime permission dialog closes.
        if (code == 1 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) recreate();
    }
    @Override protected void onDestroy() {
        super.onDestroy();
        // Each launch uses a fresh guest machine in the dedicated :game process.
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}

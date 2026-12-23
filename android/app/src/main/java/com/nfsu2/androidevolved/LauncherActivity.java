package com.nfsu2.androidevolved;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Launcher in the style of the MW and Carbon ports: game files and JUGAR on the left, options on the
 * right (Vulkan driver, resolution, frame cap, widescreen, compatibility).
 */
public final class LauncherActivity extends Activity {
    private static final int REQUEST_DRIVER_ZIP = 45, REQUEST_DRIVER_PROBE = 46, REQUEST_GAME_FOLDER = 47, REQUEST_GAME_ZIP = 48;
    private static final int REQUEST_METER_PLACE = 49; // Options > Meter position > Where I put it
    // the player's copy again, to take only the file of a language the prepared game lacks
    private static final int REQUEST_LANGUAGE_FOLDER = 50, REQUEST_LANGUAGE_FILE = 51;
    // NFSU2 green.
    private static final int ACCENT = 0xFF8EE03A;

    private LinearLayout checksList, optionsList;
    private TextView status;
    private Button play, prepare, prepareZip;
    private TextView whereOnPc;
    private boolean playAfterProbe, checkingUpdates, resumed, preparing;
    /** The language chosen for the copy being prepared. */
    private GameFiles.Language preparingLanguage = GameFiles.LANGUAGES[0];
    /** The language whose file is being fetched from the player's copy. */
    private GameFiles.Language fetchingLanguage = GameFiles.LANGUAGES[0];
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        GameMods.use(GameFiles.root(this));
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        setContentView(buildScreen());
        checkUpdates(false);
        String updated = ReleaseUpdates.pendingWhatsNew(this);
        if (updated != null) showWhatsNew(updated);
    }

    /** First launch after an update: the installed version's release notes from GitHub. */
    private void showWhatsNew(String version) {
        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(getString(R.string.whats_new_title, version))
                .setMessage(R.string.whats_new_loading)
                .setPositiveButton(R.string.ok, (d, which) -> ReleaseUpdates.whatsNewSeen(this))
                .setNeutralButton(R.string.view_on_github, (d, which) -> {
                    ReleaseUpdates.whatsNewSeen(this);
                    openUrl(Uri.parse("https://github.com/iCleyvin/NFSU2-Mali/releases/tag/v" + Uri.encode(version)));
                })
                .setOnCancelListener(d -> ReleaseUpdates.whatsNewSeen(this))
                .show();
        ReleaseUpdates.releaseNotes(this, version, notes -> {
            if (!dialog.isShowing()) return;
            if (notes.text == null) { dialog.setMessage(getString(R.string.whats_new_failed, notes.error)); return; }
            // In the app, skip the download/install preamble of the release page.
            int start = notes.text.indexOf("Novedades");
            dialog.setMessage(start > 0 ? notes.text.substring(start) : notes.text);
        });
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        refresh();
        String crash = Diagnostics.unreportedCrash(this);
        if (crash != null) {
            Diagnostics.acknowledgeCrashes(this);
            String cause = Diagnostics.crashCause(this);
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(R.string.crash_title)
                    .setMessage((cause == null ? "" : cause + "\n\n") + getString(R.string.crash_message, crash))
                    .setPositiveButton(R.string.report_on_github, (dialog, which) -> prepareReport(crash))
                    .setNegativeButton(R.string.not_now, null).show();
        }
    }

    @Override protected void onPause() {
        resumed = false;
        super.onPause();
    }

    // ---- Screen ------------------------------------------------------------------------------------------

    private View buildScreen() {
        FrameLayout screen = new FrameLayout(this);
        screen.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF060D08, 0xFF0B2210, 0xFF060D08}));
        LinearLayout columns = new LinearLayout(this);
        columns.setPadding(dp(24), dp(10), dp(24), dp(10));
        screen.addView(columns, new FrameLayout.LayoutParams(-1, -1));

        // Left: logo, game files and JUGAR.
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_HORIZONTAL);
        ScrollView leftScroll = new ScrollView(this);
        leftScroll.setFillViewport(true);
        leftScroll.addView(left);
        columns.addView(leftScroll, new LinearLayout.LayoutParams(0, -1, 1.1f));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.icono);
        logo.setAdjustViewBounds(true);
        header.addView(logo, new LinearLayout.LayoutParams(dp(76), dp(76)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        titles.addView(label("Need for Speed Underground 2", 18, Color.WHITE, true));
        titles.addView(label(getString(R.string.launcher_subtitle), 12, 0x99FFFFFF, false));
        header.addView(titles);
        left.addView(header, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout card = card();
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(8);
        left.addView(card, cardParams);
        card.addView(label(getString(R.string.game_files_header), 12, ACCENT, true));
        status = label("", 13, 0xDDFFFFFF, false);
        status.setPadding(0, dp(4), 0, dp(6));
        card.addView(status);
        checksList = new LinearLayout(this);
        checksList.setOrientation(LinearLayout.VERTICAL);
        card.addView(checksList);

        play = actionButton(getString(R.string.play), true);
        play.setOnClickListener(view -> play());
        LinearLayout.LayoutParams playParams = new LinearLayout.LayoutParams(-1, dp(54));
        playParams.topMargin = dp(8);
        left.addView(play, playParams);

        // Preparing the player's copy: the game folder from a PC, or a ZIP or disc image of it (GameFiles).
        prepare = actionButton(getString(R.string.setup_pick_folder), true);
        // A sentence, not a one-word PLAY: smaller and without the spacing, so it fits on a narrow screen.
        prepare.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        prepare.setLetterSpacing(0f);
        prepare.setOnClickListener(view -> chooseLanguageThen(REQUEST_GAME_FOLDER));
        LinearLayout.LayoutParams prepareParams = new LinearLayout.LayoutParams(-1, dp(54));
        prepareParams.topMargin = dp(8);
        left.addView(prepare, prepareParams);
        prepareZip = actionButton(getString(R.string.setup_pick_zip), false);
        prepareZip.setOnClickListener(view -> chooseLanguageThen(REQUEST_GAME_ZIP));
        LinearLayout.LayoutParams zipParams = new LinearLayout.LayoutParams(-1, dp(46));
        zipParams.topMargin = dp(10);
        left.addView(prepareZip, zipParams);
        // The short guide for a game installed on a PC (the README has the long one).
        whereOnPc = label(getString(R.string.pc_guide_button), 15, ACCENT, true);
        whereOnPc.setPaintFlags(whereOnPc.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        whereOnPc.setGravity(Gravity.CENTER);
        whereOnPc.setPadding(0, dp(10), 0, dp(10));
        whereOnPc.setOnClickListener(view -> new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.pc_guide_title).setMessage(R.string.pc_guide_message)
                .setPositiveButton(R.string.ok, null).show());
        left.addView(whereOnPc, new LinearLayout.LayoutParams(-1, -2));

        Button channel = actionButton(getString(R.string.developer_channel), false);
        channel.setOnClickListener(view -> openChannel());
        LinearLayout.LayoutParams channelParams = new LinearLayout.LayoutParams(-1, dp(46));
        channelParams.topMargin = dp(10);
        left.addView(channel, channelParams);

        // Right: options.
        LinearLayout right = card();
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, -1, 1f);
        rightParams.leftMargin = dp(24);
        columns.addView(right, rightParams);
        right.addView(label(getString(R.string.options_header), 12, ACCENT, true));
        TextView note = label(getString(R.string.options_note), 12, 0x88FFFFFF, false);
        note.setPadding(0, dp(2), 0, dp(4));
        right.addView(note);
        ScrollView scroll = new ScrollView(this);
        optionsList = new LinearLayout(this);
        optionsList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(optionsList);
        right.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        return screen;
    }

    private void refresh() {
        File root = GameFiles.root(this);
        checksList.removeAllViews();
        boolean ready = GameFiles.ready(this);
        if (preparing) {
            // the copy says how far it got in status
        } else if (!ready) {
            status.setText(R.string.setup_intro);
        } else {
            // The same light check as before PLAY, each time the card shows: never "checked" when a file is gone.
            String problem = GameFiles.problem(this, GameOptions.language(this));
            if (problem != null) {
                status.setText(R.string.verify_title);
                addCheck(problem, false, true);
                // only the language's file is missing: one button takes it from the player's copy
                GameFiles.Language missing = GameFiles.missingLanguage(this, GameOptions.language(this));
                if (missing != null) {
                    Button fetch = actionButton(getString(R.string.language_get, missing.label), false);
                    fetch.setEnabled(!preparing);
                    fetch.setOnClickListener(view -> fetchLanguage(missing));
                    LinearLayout.LayoutParams fetchParams = new LinearLayout.LayoutParams(-1, dp(46));
                    fetchParams.topMargin = dp(6);
                    checksList.addView(fetch, fetchParams);
                }
            } else {
                status.setText(getString(R.string.setup_ready, GameFiles.language(GameOptions.language(this)).label));
                addCheck(getString(R.string.check_game), true, true);
            }
            addCheck(getString(R.string.check_widescreen),
                    new File(root, "scripts/NFSUnderground2.WidescreenFix.dat").isFile(), false);
            // The mods folder (GameMods): created with its instructions, its mods listed here.
            String modsProblem = GameMods.prepare(this);
            if (modsProblem != null) addCheck(modsProblem, false, false);
            List<String> mods = GameMods.names();
            if (!mods.isEmpty()) addCheck(GameOptions.get(this, GameOptions.MODS).equals("on")
                    ? getString(R.string.check_mods, String.join(", ", mods)) : getString(R.string.check_mods_off, mods.size()), true, true);
        }
        boolean playable = ready && !preparing;
        play.setVisibility(ready ? View.VISIBLE : View.GONE);
        play.setEnabled(playable);
        play.setAlpha(playable ? 1f : .45f);
        prepare.setVisibility(ready ? View.GONE : View.VISIBLE);
        prepareZip.setVisibility(ready ? View.GONE : View.VISIBLE);
        whereOnPc.setVisibility(ready ? View.GONE : View.VISIBLE);
        prepare.setEnabled(!preparing);
        prepareZip.setEnabled(!preparing);
        refreshOptions();
    }

    private void refreshOptions() {
        optionsList.removeAllViews();
        GpuDrivers.Driver driver = GpuDrivers.selected(this);
        // Custom drivers (libadrenotools) exist only in the 64-bit build.
        if (android.os.Process.is64Bit())
            optionsList.addView(optionRow(getString(R.string.vulkan_driver), driver == null ? getString(R.string.driver_system_short) : driver.name, this::chooseDriver));
        optionsList.addView(optionRow(getString(R.string.option_probe), getString(R.string.option_probe_value), () -> probeDriver(false)));
        optionsList.addView(optionRow(getString(R.string.language), languageLabel(), this::chooseLanguage));
        optionsList.addView(optionRow(getString(R.string.cache_reset_title), getString(R.string.option_reset_cache_value), () -> GraphicsCache.prompt(this)));
        boolean meter = !MeterView.OFF.equals(GameOptions.get(this, GameOptions.METER));
        for (GameOptions.Option option : GameOptions.ALL) {
            if (option.key.equals(GameOptions.METER_SIZE) && !meter) continue; // like its place, only while there is a meter
            optionsList.addView(optionRow(option.title(this), option.label(this, GameOptions.get(this, option.key)), () -> chooseOption(option)));
            // the meter's place, only while there is a meter
            if (option.key.equals(GameOptions.METER) && meter)
                optionsList.addView(optionRow(getString(R.string.meter_place), getString(MeterPlacement.nameOf(GameOptions.get(this, GameOptions.METER), meterPlace())), this::chooseMeterPlace));
        }
        optionsList.addView(optionRow(getString(R.string.online_server), GameOptions.onlineServer(this), this::chooseOnlineServer));
        optionsList.addView(optionRow(getString(R.string.option_updates),
                checkingUpdates ? getString(R.string.updates_checking) : getString(R.string.version_value, ReleaseUpdates.installed(this)), () -> checkUpdates(true)));
        optionsList.addView(optionRow(getString(R.string.option_report), getString(R.string.option_report_value), () -> prepareReport(null)));
    }

    // ---- Options ---------------------------------------------------------------------------------------

    private String languageLabel() { return GameFiles.language(GameOptions.language(this)).label; }

    /** Every language of the game; one whose file the prepared game lacks has it copied from the player's copy first. */
    private void chooseLanguage() {
        List<GameFiles.Language> found = GameFiles.installed(this);
        GameFiles.Language[] all = GameFiles.LANGUAGES;
        String[] names = new String[all.length];
        int checked = -1;
        for (int i = 0; i < all.length; i++) {
            names[i] = found.contains(all[i]) || !GameFiles.ready(this) ? all[i].label : getString(R.string.language_needs_file, all[i].label);
            if (all[i].guest.equals(GameOptions.language(this))) checked = i;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(R.string.language)
                .setSingleChoiceItems(names, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (GameFiles.ready(this) && !found.contains(all[which])) { fetchLanguage(all[which]); return; }
                    GameOptions.prefs(this).edit().putString(GameOptions.LANGUAGE, all[which].guest).apply();
                    refresh();
                }).setNegativeButton(R.string.cancel, null).show();
    }

    /** Takes the file of {@code language} from the copy the game was prepared from, or asks for the copy if that is gone. */
    private void fetchLanguage(GameFiles.Language language) {
        fetchingLanguage = language;
        Uri source = GameOptions.source(this);
        if (source != null && canRead(source)) copyLanguage(source, GameOptions.sourceIsFile(this), language, true);
        else askLanguageSource(language, null);
    }

    /** Asks for the player's copy (folder, ZIP or disc image) to take one language file from; {@code why}: what failed. */
    private void askLanguageSource(GameFiles.Language language, String why) {
        fetchingLanguage = language;
        String path = GameFiles.languagePath(language);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.language_title)
                .setMessage(why == null ? getString(R.string.language_ask_source, language.label, path)
                        : getString(R.string.language_source_failed, language.label, why))
                .setPositiveButton(R.string.language_pick_folder, (dialog, which) -> startPicker(readable(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)),
                        REQUEST_LANGUAGE_FOLDER, getString(R.string.language_title)))
                .setNeutralButton(R.string.language_pick_file, (dialog, which) -> startPicker(readable(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")), REQUEST_LANGUAGE_FILE, getString(R.string.language_title)))
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** Copies one language file in the background; then that language is the game's. Every failure is said as it is. */
    private void copyLanguage(Uri source, boolean file, GameFiles.Language language, boolean remembered) {
        preparing = true;
        status.setText(getString(R.string.language_copying, language.label, 0L));
        refresh();
        worker.execute(() -> {
            long[] shown = {-1};
            GameFiles.Progress progress = (done, total) -> {
                long percent = total <= 0 ? 0 : done * 100 / total;
                if (percent == shown[0]) return;
                shown[0] = percent;
                main.post(() -> status.setText(getString(R.string.language_copying, language.label, percent)));
            };
            try {
                GameFiles.addLanguage(this, source, file, language, progress);
                GameOptions.prefs(this).edit().putString(GameOptions.LANGUAGE, language.guest).apply();
                if (!remembered) rememberSource(source, file);
                main.post(() -> {
                    preparing = false;
                    refresh();
                    message(getString(R.string.language_title), getString(R.string.language_added, language.label));
                });
            } catch (Throwable error) {  // also an Error: never without a word
                android.util.Log.e("NFSU2", "Copying the language file failed", error);
                String why = error instanceof GameFiles.Refused ? error.getMessage() : getString(R.string.setup_failed, GameFiles.explain(this, error));
                main.post(() -> {
                    preparing = false;
                    refresh();
                    // from the remembered copy: say why, and offer to choose it again; a copy just chosen: say why
                    if (remembered) askLanguageSource(language, why);
                    else message(getString(R.string.language_title), why);
                });
            }
        });
    }

    /** A picker's choice that can be kept: the copy is read again later for a language file. */
    private static Intent readable(Intent pick) {
        return pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    }

    /** Keeps Android's permission to read the player's copy past this session; false if Android would not. */
    private boolean keepReading(Uri source) {
        try {
            getContentResolver().takePersistableUriPermission(source, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return true;
        } catch (RuntimeException refused) {
            // the copy is read now all the same; only a later language file will ask for it again
            android.util.Log.w("NFSU2", "No lasting permission for " + source, refused);
            return false;
        }
    }

    /** The copy the game comes from, for its language files; the permission for the one before is given back. */
    private void rememberSource(Uri source, boolean file) {
        Uri before = GameOptions.source(this);
        if (before != null && !before.equals(source)) {
            try { getContentResolver().releasePersistableUriPermission(before, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch (RuntimeException alreadyGone) { android.util.Log.i("NFSU2", "Permission already gone: " + before); }
        }
        if (canRead(source)) GameOptions.rememberSource(this, source, file);
    }

    private boolean canRead(Uri source) {
        for (android.content.UriPermission kept : getContentResolver().getPersistedUriPermissions())
            if (kept.getUri().equals(source) && kept.isReadPermission()) return true;
        return false;
    }

    /** Asks the language of the game, then opens Android's picker for the copy. */
    private void chooseLanguageThen(int request) {
        String[] names = new String[GameFiles.LANGUAGES.length];
        for (int i = 0; i < names.length; i++) names[i] = GameFiles.LANGUAGES[i].label;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(R.string.setup_language)
                .setItems(names, (dialog, which) -> {
                    preparingLanguage = GameFiles.LANGUAGES[which];
                    // Any file: file managers give .iso, .bin or .mdf files many different types, and GameFiles tells
                    // a wrong pick (a RAR, the installer...) by its content, with a message that says what it is.
                    Intent pick = readable(request == REQUEST_GAME_FOLDER ? new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                            : new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"));
                    startPicker(pick, request, getString(R.string.setup_title));
                }).setNegativeButton(R.string.cancel, null).show();
    }

    /** Opens one of Android's pickers, or says why there is none. */
    private void startPicker(Intent pick, int request, String title) {
        try { startActivityForResult(pick, request); }
        catch (android.content.ActivityNotFoundException error) { message(title, getString(R.string.no_picker, String.valueOf(error.getMessage()))); }
    }

    /** Copies the picked copy in the background, saying how far it got. */
    private void prepareGame(Uri source, boolean file) {
        preparing = true;
        GameFiles.Language language = preparingLanguage;
        status.setText(R.string.setup_checking);
        refresh();
        worker.execute(() -> {
            long[] shown = {-1};
            GameFiles.Progress progress = (done, total) -> {
                long percent = total <= 0 ? 0 : done * 100 / total;
                if (percent == shown[0]) return;
                shown[0] = percent;
                main.post(() -> status.setText(getString(R.string.setup_copying, percent, GameFiles.gigabytes(total))));
            };
            try {
                if (file) GameFiles.fromFile(this, source, language, progress);
                else GameFiles.fromFolder(this, source, language, progress);
                GameOptions.prefs(this).edit().putString(GameOptions.LANGUAGE, language.guest).apply();
                rememberSource(source, file);
                main.post(() -> {
                    preparing = false;
                    refresh();
                    message(getString(R.string.setup_title), getString(R.string.setup_done));
                });
            } catch (Throwable error) {  // also an Error: the copy must never stop without a word
                android.util.Log.e("NFSU2", "Preparing the game failed", error);
                main.post(() -> {
                    preparing = false;
                    refresh();
                    message(getString(R.string.setup_title), error instanceof GameFiles.Refused ? error.getMessage()
                            : getString(R.string.setup_failed, GameFiles.explain(this, error)));
                });
            }
        });
    }

    private void chooseOption(GameOptions.Option option) {
        String current = GameOptions.get(this, option.key);
        int checked = 0;
        for (int i = 0; i < option.values.length; i++) if (option.values[i].equals(current)) checked = i;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(option.title(this))
                .setSingleChoiceItems(option.labels(this), checked, (dialog, which) -> {
                    GameOptions.set(this, option.key, option.values[which]);
                    dialog.dismiss(); refreshOptions();
                }).setNegativeButton(R.string.cancel, null).show();
    }

    /** The meter's place as its design uses it: the line only at the top or the bottom. */
    private String meterPlace() {
        return MeterPlacement.forDesign(GameOptions.get(this, GameOptions.METER), GameOptions.meterPlace(this), GameOptions.meterSpot(this));
    }

    /** Options > Meter position: the nine places, or "Where I put it" on its own screen (MeterPlacementActivity). */
    private void chooseMeterPlace() {
        String design = GameOptions.get(this, GameOptions.METER);
        MeterPlaceDialog.show(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, design, meterPlace(), chosen -> {
            if (!MeterPlacement.CUSTOM.equals(chosen)) { saveMeterPlace(chosen, null); return; }
            String now = GameOptions.meterPlacement(this).spot();
            startActivityForResult(MeterPlacementActivity.intent(this, design, GameOptions.get(this, GameOptions.METER_SIZE), now), REQUEST_METER_PLACE);
        });
    }

    private void saveMeterPlace(String place, String spot) {
        if (!GameOptions.saveMeterPlace(this, place, spot))
            message(getString(R.string.meter_place), getString(R.string.meter_place_not_saved,
                    android.text.format.Formatter.formatShortFileSize(this, getFilesDir().getUsableSpace())));
        refreshOptions();
    }

    private void chooseOnlineServer() {
        android.widget.EditText input = new android.widget.EditText(this);
        input.setSingleLine(true);
        input.setText(GameOptions.onlineServer(this));
        input.setSelection(input.getText().length());
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(R.string.online_server)
                .setMessage(R.string.online_server_message)
                .setView(box)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (!GameOptions.validServer(value)) { message(getString(R.string.online_server), getString(R.string.online_server_invalid, value)); return; }
                    GameOptions.prefs(this).edit().putString(GameOptions.ONLINE_SERVER, value).apply();
                    refreshOptions();
                })
                .setNeutralButton(R.string.restore, (dialog, which) -> {
                    GameOptions.prefs(this).edit().remove(GameOptions.ONLINE_SERVER).apply();
                    refreshOptions();
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** Title of the driver dialog: this phone's GPU and the driver that suits it (GpuAdvice). */
    private android.view.View driverAdviceTitle() {
        String renderer = GpuAdvice.renderer(this);
        float density = getResources().getDisplayMetrics().density;
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int padding = Math.round(22 * density);
        box.setPadding(padding, padding, padding, Math.round(6 * density));
        android.widget.TextView title = new android.widget.TextView(this);
        title.setText(R.string.vulkan_driver);
        title.setTextSize(20);
        title.setTextColor(0xFFFFFFFF);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        android.widget.TextView advice = new android.widget.TextView(this);
        List<String> broken = GpuDrivers.broken(this);
        advice.setText((renderer.isEmpty() ? "" : "GPU: " + renderer + "\n") + GpuAdvice.advice(this, GpuAdvice.family(renderer))
                + (broken.isEmpty() ? "" : "\n\n" + getString(R.string.driver_broken, String.join("\n", broken))));
        advice.setTextSize(14);
        advice.setTextColor(0xCCFFFFFF);
        advice.setPadding(0, Math.round(8 * density), 0, 0);
        box.addView(title);
        box.addView(advice);
        return box;
    }

    private void chooseDriver() {
        List<GpuDrivers.Driver> drivers = GpuDrivers.list(this);
        String[] names = new String[drivers.size() + 1];
        names[0] = getString(R.string.driver_system);
        int selected = 0;
        for (int i = 0; i < drivers.size(); ++i) {
            names[i + 1] = drivers.get(i).name;
            if (drivers.get(i).id.equals(GpuDrivers.selectedId(this))) selected = i + 1;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setCustomTitle(driverAdviceTitle())
                .setSingleChoiceItems(names, selected, (dialog, which) -> {
                    GpuDrivers.select(this, which == 0 ? "" : drivers.get(which - 1).id);
                    refreshOptions(); dialog.dismiss();
                    String renderer = GpuAdvice.renderer(this);
                    if (which > 0 && GpuAdvice.mismatched(GpuAdvice.family(renderer), drivers.get(which - 1).name))
                        message(getString(R.string.vulkan_driver), getString(R.string.driver_mismatch, renderer));
                })
                .setPositiveButton(R.string.import_zip, (dialog, which) -> startPicker(
                        new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),
                        REQUEST_DRIVER_ZIP, getString(R.string.vulkan_driver)))
                .setNeutralButton(R.string.remove_selected, (dialog, which) -> {
                    GpuDrivers.Driver driver = GpuDrivers.selected(this);
                    if (driver == null) return;
                    try { GpuDrivers.remove(this, driver); refreshOptions(); }
                    catch (java.io.IOException error) { message(getString(R.string.vulkan_driver), GpuDrivers.errorText(this, error)); }
                })
                .setNegativeButton(R.string.back, null).show();
    }

    private void probeDriver(boolean thenPlay) {
        playAfterProbe = thenPlay;
        play.setEnabled(false);
        startActivityForResult(new Intent(this, GpuProbeActivity.class), REQUEST_DRIVER_PROBE);
    }

    private void showDriverReport(String report) {
        play.setEnabled(true);
        try {
            org.json.JSONObject gpu = new org.json.JSONObject(report);
            boolean failed = gpu.optBoolean("driverLoadFailed") || gpu.has("probeError");
            if (playAfterProbe && !failed && gpu.optBoolean("compatible")) { playAfterProbe = false; launch(); return; }
            // The player pressed PLAY: a driver that loads but lacks a feature the
            // probe checks may still run the game (issue #1107), so offer it.
            boolean wantedToPlay = playAfterProbe && !failed;
            playAfterProbe = false;
            String text = failed ? getString(R.string.driver_probe_failed, gpu.optString("probeError", getString(R.string.driver_probe_error_default)))
                    : getString(R.string.driver_report, gpu.optString("gpu"), gpu.optString("vulkan"),
                            gpu.optString("driverName", "—"), gpu.optString("driverInfo", ""),
                            getString(gpu.optBoolean("bcTextures") ? R.string.bc_on_gpu : R.string.bc_on_cpu))
                      + (gpu.optString("vertexFormatsMissing").isEmpty() ? ""
                              : "\n" + getString(R.string.driver_vertex_missing, gpu.optString("vertexFormatsMissing")))
                      + "\n" + (gpu.optBoolean("compatible") ? getString(R.string.driver_compatible)
                              : getString(R.string.driver_missing_features, String.valueOf(gpu.optJSONArray("missing"))));
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(R.string.probe_title).setMessage(text).setPositiveButton(R.string.ok, null)
                    .setNeutralButton(R.string.use_system_driver, (dialog, which) -> { GpuDrivers.select(this, ""); refreshOptions(); })
                    .setNegativeButton(wantedToPlay ? getString(R.string.play_anyway) : null, wantedToPlay ? (dialog, which) -> launch() : null)
                    .show();
        } catch (Exception error) { message(getString(R.string.probe_title), getString(R.string.probe_invalid, error.getMessage())); }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        // A picker closed without a choice falls through every branch: the player cancelled it, nothing to say.
        if ((requestCode == REQUEST_GAME_FOLDER || requestCode == REQUEST_GAME_ZIP) && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            keepReading(data.getData());
            prepareGame(data.getData(), requestCode == REQUEST_GAME_ZIP);
        } else if ((requestCode == REQUEST_LANGUAGE_FOLDER || requestCode == REQUEST_LANGUAGE_FILE) && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            keepReading(data.getData());
            copyLanguage(data.getData(), requestCode == REQUEST_LANGUAGE_FILE, fetchingLanguage, false);
        } else if (requestCode == REQUEST_METER_PLACE && resultCode == RESULT_OK && data != null) {
            saveMeterPlace(MeterPlacement.CUSTOM, data.getStringExtra(MeterPlacementActivity.SPOT));
        } else if (requestCode == REQUEST_DRIVER_PROBE) {
            showDriverReport(resultCode == RESULT_OK && data != null ? data.getStringExtra("gpu_report")
                    : "{\"probeError\":" + org.json.JSONObject.quote(getString(R.string.probe_cancelled)) + ",\"driverLoadFailed\":true}");
        } else if (requestCode == REQUEST_DRIVER_ZIP && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri zip = data.getData();
            status.setText(R.string.driver_importing);
            worker.execute(() -> {
                try {
                    GpuDrivers.Driver driver = GpuDrivers.importZip(this, zip);
                    main.post(() -> {
                        GpuDrivers.select(this, driver.id); refresh();
                        status.setText(getString(R.string.driver_imported, driver.name));
                    });
                } catch (Exception error) {
                    android.util.Log.e("NFSU2", "Driver import failed", error);
                    main.post(() -> { refresh(); message(getString(R.string.vulkan_driver), getString(R.string.driver_import_failed, GpuDrivers.errorText(this, error))); });
                }
            });
        }
    }

    // ---- Updates and reports ---------------------------------------------------------------------------

    private void checkUpdates(boolean manual) {
        if (checkingUpdates) return;
        checkingUpdates = true;
        if (optionsList != null) refreshOptions();
        ReleaseUpdates.check(this, manual, result -> {
            checkingUpdates = false;
            if (isFinishing() || isDestroyed()) return;
            refreshOptions();
            if (result.error != null) { if (manual) message(getString(R.string.updates_title), result.error); return; }
            if (!ReleaseVersion.newer(result.tag, ReleaseUpdates.installed(this))) {
                if (manual) message(getString(R.string.updates_title), getString(R.string.updates_latest, ReleaseUpdates.installed(this)));
                return;
            }
            android.content.SharedPreferences updates = ReleaseUpdates.prefs(this);
            if (!manual && result.tag.equals(updates.getString("notified_tag", ""))) return;
            updates.edit().putString("notified_tag", result.tag).apply();
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(getString(R.string.update_available_title, result.tag))
                    .setMessage(R.string.update_available_message)
                    .setPositiveButton(R.string.update, (dialog, which) -> openUrl(Uri.parse(result.url)))
                    .setNegativeButton(R.string.later, null).show();
        });
    }

    /**
     * Opens a GitHub issue with the error lines of the last session already written: most players
     * cannot attach a file. The longer log is left on the clipboard, and the full ZIP can still be
     * saved when a developer asks for it.
     */
    private void prepareReport(String crash) {
        status.setText(R.string.report_preparing);
        worker.execute(() -> {
            try {
                Diagnostics.Issue issue = Diagnostics.issue(this, crash);
                main.post(() -> {
                    refresh();
                    if (isFinishing() || isDestroyed()) return;
                    new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle(R.string.report_on_github)
                            .setMessage(R.string.report_message)
                            .setPositiveButton(R.string.open_github, (dialog, which) -> {
                                try {
                                    ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(
                                            android.content.ClipData.newPlainText("log", issue.log));
                                } catch (RuntimeException error) {
                                    // The issue still opens; the player is told the long log is not on the clipboard.
                                    android.widget.Toast.makeText(this, getString(R.string.clipboard_failed, String.valueOf(error.getMessage())),
                                            android.widget.Toast.LENGTH_LONG).show();
                                }
                                openUrl(issue.uri);
                            })
                            .setNeutralButton(R.string.save_zip, (dialog, which) -> saveReportZip())
                            .setNegativeButton(R.string.cancel, null).show();
                });
            } catch (Exception error) {
                main.post(() -> { refresh(); message(getString(R.string.option_report), getString(R.string.report_failed, GameFiles.explain(this, error))); });
            }
        });
    }

    private void saveReportZip() {
        worker.execute(() -> {
            try {
                String location = Diagnostics.saveToDownloads(this, Diagnostics.createReport(this));
                main.post(() -> message(getString(R.string.save_zip), getString(R.string.saved_in, location)));
            } catch (Exception error) {
                main.post(() -> message(getString(R.string.option_report), getString(R.string.report_failed, GameFiles.explain(this, error))));
            }
        });
    }

    private void openUrl(Uri uri) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
        catch (android.content.ActivityNotFoundException error) { message("GitHub", getString(R.string.no_browser, uri.toString())); }
    }

    // ---- Launch ----------------------------------------------------------------------------------------

    private void play() {
        if (refuseBrokenGame()) return;
        if (warnBrokenDriver()) return;
        if (refuseOldProcessor()) return;
        if (suggest64BitApk()) return;
        if (warnUnsupportedMods()) return;
        if (suggestLighterSettings()) return;
        if (android.os.Process.is64Bit() && GpuDrivers.selected(this) != null) probeDriver(true);
        else launch();
    }

    // SoCs whose GPU cannot run the game at 75-100% resolution: PowerVR BXM/GE83xx,
    // Mali-G52/G57 MC1-2, Adreno 610/613/619. Moto g54 reports (MT6855) showed lag and
    // audio cuts at native resolution. Asked once; the options stay the player's.
    private static final String[] WEAK_GPU_SOCS = {"MT6855", "MT6765", "MT6762", "MT6768", "MT6769", "MT6785",
            "MT6789", "MT6833", "MT6835", "T606", "T612", "T616", "T618", "UMS9230", "SC9863", "SM6225", "SM4350",
            "SM4450", "SM6115"};

    // A 64-bit phone running the 32-bit APK: slower code and no Turnip/PanVK drivers.
    // About 40 reports in two weeks came from such phones (Dimensity 7050, Helio G85/G99,
    // Snapdragon 4 Gen 2). The arm64 APK installs over this one and keeps the saves.
    // Asked once.
    // .asi/.dll/.exe files in the mods folder cannot run: the game is the lifted original
    // executable. Said once for each set of such files.
    private boolean warnUnsupportedMods() {
        if (!GameOptions.get(this, GameOptions.MODS).equals("on")) return false;
        List<String> code = GameMods.unsupported();
        String key = String.join("|", code);
        if (code.isEmpty() || key.equals(GameOptions.prefs(this).getString("mods_unsupported_shown", ""))) return false;
        GameOptions.prefs(this).edit().putString("mods_unsupported_shown", key).apply();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.mods_unsupported_title)
                .setMessage(getString(R.string.mods_unsupported_message, String.join("\n", code)))
                .setPositiveButton(R.string.play_as_is, (dialog, which) -> play())
                .show();
        return true;
    }

    /** The prepared game must be whole before the game opens: otherwise it would stop on a black screen. */
    private boolean refuseBrokenGame() {
        String problem = GameFiles.problem(this, GameOptions.language(this));
        if (problem == null) return false;
        GameFiles.Language missing = GameFiles.missingLanguage(this, GameOptions.language(this));
        if (missing != null) {  // only the language's file: take it from the player's copy, nothing more
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(R.string.verify_title)
                    .setMessage(problem)
                    .setPositiveButton(getString(R.string.language_get, missing.label), (dialog, which) -> fetchLanguage(missing))
                    .setNegativeButton(R.string.cancel, null).show();
            return true;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.verify_title)
                .setMessage(getString(R.string.verify_message, problem))
                .setPositiveButton(R.string.prepare_again, (dialog, which) -> {
                    try { GameFiles.unprepare(this); }
                    catch (java.io.IOException error) { message(getString(R.string.verify_title), error.getMessage()); }
                    refresh();
                })
                .setNegativeButton(R.string.cancel, null).show();
        return true;
    }

    /** The chosen driver can no longer be read: the game would quietly use the system one. */
    private boolean warnBrokenDriver() {
        if (!android.os.Process.is64Bit() || GpuDrivers.selectedId(this).isEmpty() || GpuDrivers.selected(this) != null) return false;
        List<String> broken = GpuDrivers.broken(this);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.vulkan_driver)
                .setMessage(getString(R.string.driver_selected_broken, broken.isEmpty() ? "—" : String.join("\n", broken)))
                .setPositiveButton(R.string.use_system_driver, (dialog, which) -> { GpuDrivers.select(this, ""); refreshOptions(); play(); })
                .setNegativeButton(R.string.cancel, null).show();
        return true;
    }

    private boolean suggest64BitApk() {
        if (android.os.Process.is64Bit() || Build.SUPPORTED_64_BIT_ABIS.length == 0
                || GameOptions.prefs(this).getBoolean("abi_asked", false)) return false;
        GameOptions.prefs(this).edit().putBoolean("abi_asked", true).apply();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.abi_title)
                .setMessage(R.string.abi_message)
                .setPositiveButton(R.string.download_arm64, (dialog, which) -> openUrl(Uri.parse(ReleaseUpdates.LATEST_PAGE)))
                .setNegativeButton(R.string.play_as_is, (dialog, which) -> play())
                .show();
        return true;
    }

    private boolean suggestLighterSettings() {
        if (Build.VERSION.SDK_INT < 31 || GameOptions.prefs(this).getBoolean("light_settings_asked", false)) return false;
        String soc = Build.SOC_MODEL == null ? "" : Build.SOC_MODEL.toUpperCase(java.util.Locale.ROOT);
        boolean weak = false;
        for (String model : WEAK_GPU_SOCS) if (soc.contains(model)) weak = true;
        String resolution = GameOptions.get(this, GameOptions.RESOLUTION);
        if (!weak || !(resolution.equals("100") || resolution.equals("75"))) return false;
        GameOptions.prefs(this).edit().putBoolean("light_settings_asked", true).apply();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.light_title)
                .setMessage(R.string.light_message)
                .setPositiveButton(R.string.use_light_settings, (dialog, which) -> {
                    GameOptions.prefs(this).edit().putString(GameOptions.RESOLUTION, "50").apply();
                    refreshOptions();
                    play();
                })
                .setNegativeButton(R.string.play_as_is, (dialog, which) -> play())
                .show();
        return true;
    }

    // The game code is built for ARMv8.2 cores (Cortex-A55, A75, A76 and newer), whose instructions an older core
    // (Cortex-A53, A73) does not have: there the game would close on its first frame without a word. This reads the
    // features the kernel reports for those instructions; if it cannot tell, it lets the game try.
    static boolean processorSupported() {
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader("/proc/cpuinfo"))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (!line.startsWith("Features")) continue;
                String features = line + " ";
                return features.contains(" atomics ") && features.contains(" lrcpc ") && features.contains(" asimddp ");
            }
        } catch (java.io.IOException ignored) {
            // Unreadable /proc/cpuinfo: the processor cannot be told, so the game is let try (said above).
        }
        return true;
    }

    private boolean refuseOldProcessor() {
        if (processorSupported()) return false;
        new AlertDialog.Builder(this)
                .setTitle(R.string.old_processor_title)
                .setMessage(R.string.old_processor_message)
                .setPositiveButton(R.string.developer_channel, (dialog, which) -> openChannel())
                .setNegativeButton(R.string.cancel, null)
                .show();
        return true;
    }

    private void launch() {
        // Each launch uses a fresh guest machine in the dedicated :game process.
        android.app.ActivityManager manager = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        List<android.app.ActivityManager.RunningAppProcessInfo> processes = manager.getRunningAppProcesses();
        if (processes != null) for (android.app.ActivityManager.RunningAppProcessInfo process : processes)
            if (process.uid == android.os.Process.myUid() && process.processName.equals(getPackageName() + ":game"))
                android.os.Process.killProcess(process.pid);
        int[] size = GameOptions.renderSize(this);
        String[] loader = GpuDrivers.loaderArguments(this);
        startActivity(new Intent(this, GameActivity.class)
                .putExtra("language", GameOptions.language(this))
                .putExtra("renderWidth", size[0]).putExtra("renderHeight", size[1])
                .putExtra("frameCap", Integer.parseInt(GameOptions.get(this, GameOptions.FPS)))
                .putExtra("widescreen", GameOptions.get(this, GameOptions.WIDESCREEN).equals("on"))
                .putExtra("mods", GameOptions.get(this, GameOptions.MODS).equals("on"))
                .putExtra("minimapTop", GameOptions.get(this, GameOptions.MINIMAP).equals("top"))
                .putExtra("backBuffers", Integer.parseInt(GameOptions.get(this, GameOptions.LATENCY)))
                .putExtra("cpuTextures", GameOptions.get(this, GameOptions.TEXTURES).equals("cpu"))
                .putExtra("onlineServer", GameOptions.onlineServer(this))
                .putExtra("driverLoader", loader));
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    // ---- Widgets ---------------------------------------------------------------------------------------

    private void addCheck(String name, boolean ok, boolean required) {
        TextView row = label((ok ? "✓  " : required ? "✗  " : "!  ") + name + (ok || required ? "" : " · " + getString(R.string.optional)), 13,
                ok ? 0xFF7CD992 : required ? 0xFFFF6B6B : 0xFFFFC857, false);
        row.setPadding(0, dp(2), 0, dp(2));
        checksList.addView(row);
    }

    private View optionRow(String title, String value, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x168EE03A);
        bg.setCornerRadius(dp(10));
        row.setBackground(bg);
        row.setClickable(true);
        row.setOnClickListener(v -> onClick.run());
        row.addView(label(title, 14, Color.WHITE, false), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView current = label(value + "  ›", 13, ACCENT, true);
        current.setGravity(Gravity.END);
        row.addView(current, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(5);
        row.setLayoutParams(lp);
        return row;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC0E1A12);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), 0x448EE03A);
        card.setBackground(bg);
        return card;
    }

    // The ports' official developer channel.
    // The port this fork is built on: the button credits it and takes the player there.
    static final String CHANNEL = "https://github.com/codepdbh/nfsu2-recompiled";
    private void openChannel() {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(CHANNEL))); }
        catch (android.content.ActivityNotFoundException e) { android.widget.Toast.makeText(this, CHANNEL, android.widget.Toast.LENGTH_LONG).show(); }
    }

    private Button actionButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(primary ? 0xFF0A1C05 : Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, primary ? 22 : 15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setLetterSpacing(primary ? .12f : 0f);
        GradientDrawable bg = primary
                ? new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] {0xFFB8F25A, 0xFF3FB82A})
                : new GradientDrawable();
        if (!primary) { bg.setColor(0x22FFFFFF); bg.setStroke(dp(1), 0x55FFFFFF); }
        bg.setCornerRadius(dp(14));
        b.setBackground(bg);
        b.setStateListAnimator(null);
        return b;
    }

    private TextView label(String text, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) { t.setTypeface(Typeface.DEFAULT_BOLD); t.setLetterSpacing(.06f); }
        return t;
    }

    private void message(String title, String text) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title).setMessage(text).setPositiveButton(R.string.ok, null).show();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}

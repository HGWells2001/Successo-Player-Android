package it.successoplayer.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.DownloadManager;
import android.content.ComponentName;
import android.content.Context;
import android.database.Cursor;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.view.Window;
import android.view.Gravity;
import android.util.DisplayMetrics;
import android.os.Environment;
import android.os.IBinder;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.provider.DocumentsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.content.res.ColorStateList;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.PopupMenu;
import android.widget.SeekBar;
import android.widget.ToggleButton;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.LinearLayout;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements AudioPlaybackService.Listener {
    private static final int REQ_NOTIFICATIONS = 901;
    private static final int REQ_STORAGE = 902;
    private static final int MENU_SEARCH = 1001;
    private static final int MENU_QUEUE = 1002;
    private static final int MENU_SLEEP = 1003;
    private static final int MENU_HISTORY = 1004;
    private static final int MENU_UPDATE = 1005;
    private static final int MENU_SORT = 1006;
    private static final int MENU_INFO = 1007;
    private static final int MENU_ARCHIVE = 1008;
    private String archiveYear = "";

    // Cartella pubblica utilizzata dal DownloadManager per le puntate.
    private static final String EPISODE_DOWNLOAD_FOLDER = "Successo - Storie e voci dal Novecento";
    private static final long CATALOG_CACHE_MS = 10L * 60L * 1000L;
    private static final Object CATALOG_CACHE_LOCK = new Object();
    private static final java.util.Map<String, RaiClient.Catalog> catalogCache = new java.util.HashMap<>();
    private static final java.util.Map<String, Long> catalogCacheTimes = new java.util.HashMap<>();
    private final java.util.Map<String, RaiClient.Catalog> loadedCatalogs = new java.util.HashMap<>();
    private final Set<String> loadingPrograms = new HashSet<>();
    private final ExecutorService catalogIo = Executors.newFixedThreadPool(2);
    private String currentProgram = RadioProgram.SUCCESSO;
    private Button tabSuccesso, tabCento, tabRadioInComune;
    private final java.util.Map<String, Integer> tabPositions = new java.util.HashMap<>();
    private final java.util.Map<String, Integer> tabOffsets = new java.util.HashMap<>();

    private boolean appliedDaylightTheme;
    private final Handler themeHandler = new Handler(Looper.getMainLooper());
    private final Runnable themeCheckRunnable = new Runnable() {
        @Override public void run() {
            if (destroyed || !activityStarted || isFinishing()) return;

            boolean daylightNow = AstronomyInfo.isDaylightNow();

            if (daylightNow != appliedDaylightTheme) {
                persistUiState();
                themeHandler.removeCallbacks(this);
                recreate();
                return;
            }

            themeHandler.postDelayed(this, 60000L);
        }
    };


    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler liveStatusHandler = new Handler(Looper.getMainLooper());
    private final Runnable liveStatusTick = new Runnable() {
        @Override public void run() {
            if (destroyed || !activityStarted) return;
            updateLiveRadioHint();
            liveStatusHandler.postDelayed(this, 1000L);
        }
    };
    private final Handler sleepTimerUiHandler = new Handler(Looper.getMainLooper());
    private final Runnable sleepTimerUiTick = new Runnable() {
        @Override public void run() {
            if (destroyed || !activityStarted) return;
            refreshMoreMenuState();
            sleepTimerUiHandler.postDelayed(this, 15_000L);
        }
    };
    private final List<Episode> allEpisodes = new ArrayList<>();
    private final List<Episode> visibleEpisodes = new ArrayList<>();

    private EpisodeAdapter adapter;
    private Episode selectedEpisode;
    private int selectedVisibleIndex = -1;
    // A deliberate tap must not jump the list, even when Shuffle is enabled.
    private String recentTapEpisodeId = "";
    private long recentTapExpiresAtMs;

    private AudioPlaybackService service;
    private boolean bound;
    private boolean bindingActive;
    private boolean activityStarted;
    private boolean destroyed;
    private boolean exitingApp;
    private boolean catalogLoaded;

    private boolean userSeeking;
    private boolean pendingAutoPlay;
    private boolean favoritesOnly;
    private boolean unlistenedOnly;
    private boolean shuffleEnabled;
    private int sortMode = EpisodeSort.NEWEST;
    private String searchQuery = "";
    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private final Runnable filterSearchTask = () -> {
        if (!destroyed && catalogLoaded && adapter != null) applyFilter();
    };

    private String pendingRestoreEpisodeId = "";
    private int pendingListPosition;
    private final Random random = new Random();
    private final Set<String> favoriteIds = new HashSet<>();
    private final Set<String> listenedIds = new HashSet<>();
    private final Set<String> offlineEpisodeIds = new HashSet<>();
    private String downloadingEpisodeId = "";
    private String failedDownloadEpisodeId = "";
    private long knownDurationMs;
    private Episode pendingDownload;
    private SharedPreferences prefs;
    private ApkUpdateDownloader apkUpdateDownloader;

    private TextView programSubtitle, countText, selectedTitle, selectedMeta, currentTime, totalTime, volumeText, statusText, updateDownloadHint;
    private EditText searchInput;
    private LinearLayout searchPanel, playbackDetailsPanel;
    private TextView miniTitle, miniSubtitle;
    private ImageButton miniPlayButton, miniNextButton, miniExpandButton;
    private SeekBar miniProgress;
    private boolean miniSeeking;
    private boolean playerExpanded;
    private boolean miniPlaying;
    private long miniPositionMs, miniDurationMs;
    private Button clearSearchButton, moreMenuButton;
    private ListView episodeList;
    private SeekBar seekBar, volumeBar;
    private Button favoritesFilterButton, unlistenedFilterButton;
    private ImageButton playButton, previousButton, nextButton, rewindButton, forwardButton;
    private ImageButton shuffleButton, downloadButton, openDownloadsButton;
    private ToggleButton liveAutoSwitch;
    private boolean syncingLiveSwitch;
    private ProgressBar loadingProgress, downloadProgress;
    private TextView downloadProgressText;
    private final Handler downloadHandler = new Handler(Looper.getMainLooper());
    private long activeDownloadId = -1L;
    private boolean preparingDownload;
    private DownloadManager activeDownloadManager;
    private final Runnable downloadProgressPoller = this::updateDownloadProgress;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (destroyed || !activityStarted || !bindingActive) {
                return;
            }

            service = ((AudioPlaybackService.LocalBinder) binder).getService();
            bound = true;

            service.setListener(MainActivity.this);
            service.setVolumePercent(volumeBar.getProgress());
            // The speed selector was removed; normalize existing sessions to 1×.
            service.setSpeed(1f);
            service.setShuffleEnabled(shuffleEnabled);

            synchronizePlaybackService();
            refreshMoreMenuState();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            bound = false;
            service = null;

            if (activityStarted && !destroyed) {
                setStatus("Motore audio temporaneamente disconnesso", false);
            }
        }

        @Override
        public void onBindingDied(ComponentName name) {
            bound = false;
            service = null;

            if (bindingActive) {
                try {
                    unbindService(connection);
                } catch (Exception ignored) {}
            }

            bindingActive = false;

            if (activityStarted && !destroyed) {
                mainRebindPlaybackService();
            }
        }

        @Override
        public void onNullBinding(ComponentName name) {
            bound = false;
            service = null;
            bindingActive = false;

            if (activityStarted && !destroyed) {
                setStatus("Motore audio non disponibile", false);
            }
        }
    };


    @Override
    protected void attachBaseContext(Context newBase) {
        boolean daylight = AstronomyInfo.isDaylightNow();

        Configuration config = new Configuration(newBase.getResources().getConfiguration());
        config.uiMode =
                (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                        | (daylight
                        ? Configuration.UI_MODE_NIGHT_NO
                        : Configuration.UI_MODE_NIGHT_YES);

        appliedDaylightTheme = daylight;
        super.attachBaseContext(newBase.createConfigurationContext(config));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences("successo_player", MODE_PRIVATE);
        currentProgram = RadioProgram.normalize(prefs.getString("catalog_program", RadioProgram.SUCCESSO));
        playerExpanded = prefs.getBoolean("ui_player_expanded", false);
        apkUpdateDownloader = new ApkUpdateDownloader(this, prefs);

        favoriteIds.clear();
        favoriteIds.addAll(
                prefs.getStringSet(
                        "favorite_episode_ids",
                        Collections.emptySet()
                )
        );

        listenedIds.clear();
        listenedIds.addAll(
                prefs.getStringSet(
                        "listened_episode_ids",
                        Collections.emptySet()
                )
        );

        favoritesOnly = prefs.getBoolean("favorites_only", false);
        unlistenedOnly = prefs.getBoolean("unlistened_only", false);
        if (prefs.contains("listened_only")) {
            prefs.edit().remove("listened_only").apply();
        }
        shuffleEnabled = prefs.getBoolean("shuffle_enabled", false);
        sortMode = EpisodeSort.validMode(prefs.getInt("catalog_sort_mode", EpisodeSort.NEWEST));
        searchQuery = prefs.getString("ui_search_query", "");
        if (searchQuery == null) searchQuery = "";
        if (searchQuery.length() > 100) searchQuery = searchQuery.substring(0, 100);

        bindViews();
        configureUi();
        restoreUiState(savedInstanceState);

        requestNotificationPermission();

        AstronomyScheduler.cancel(this);
        EpisodeCheckScheduler.schedule(this);
        LiveRadioScheduler.schedule(this);

        loadCatalog(false);
        // Preload the other archives independently so saved episodes
        // and the queue remain reachable across all three programs.
        for (String program : RadioProgram.all()) {
            if (!program.equals(currentProgram)) requestCatalog(program, false);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();

        activityStarted = true;
        liveStatusHandler.removeCallbacks(liveStatusTick);
        liveStatusHandler.post(liveStatusTick);
        sleepTimerUiHandler.removeCallbacks(sleepTimerUiTick);
        sleepTimerUiHandler.post(sleepTimerUiTick);
        apkUpdateDownloader.onStart();
        // Verifica aggiornamenti a ogni nuovo accesso, anche dal background.
        UpdateChecker.check(this, prefs, false);

        bindPlaybackService();
        restoreDownloadProgressIfNeeded();
        if (catalogLoaded) refreshOfflineLibraryState();
        // Prima il popup astronomico, poi il proverbio quotidiano.
        if (!showAstronomyPopupIfNeeded()) {
            showProverbPopupIfNeeded();
        }
    }

    private void mainRebindPlaybackService() {
        themeHandler.postDelayed(() -> {
            if (activityStarted && !destroyed && !bindingActive) {
                bindPlaybackService();
            }
        }, 250L);
    }

    private void bindPlaybackService() {
        if (destroyed || bindingActive || bound) return;

        Intent intent = new Intent(this, AudioPlaybackService.class);

        try {
            bindingActive = bindService(
                    intent,
                    connection,
                    Context.BIND_AUTO_CREATE
            );
        } catch (Exception e) {
            bindingActive = false;
            setStatus("Impossibile collegare il motore audio", false);
        }
    }

    private void unbindPlaybackService() {
        if (bound && service != null) {
            try {
                service.clearListener(this);
            } catch (Exception ignored) {}
        }

        if (bindingActive) {
            try {
                unbindService(connection);
            } catch (IllegalArgumentException ignored) {}
        }

        bindingActive = false;
        bound = false;
        service = null;
    }

    private void synchronizePlaybackService() {
        if (!bound || service == null || destroyed) return;

        service.setShuffleEnabled(shuffleEnabled);

        Episode active = service.getCurrentEpisode();
        if (active != null) selectedEpisode = active;
        refreshPlaybackCatalog();
        refreshMoreMenuState();

        if (active != null) {
            Episode canonical = findEpisodeById(active.id);

            selectedEpisode = canonical != null ? canonical : active;
            selectedVisibleIndex = indexOfVisible(selectedEpisode);

            updateSelectedUi(false);

            long position = service.getCurrentPositionMs();
            long duration = service.getCurrentDurationMs();

            if (duration > 0L) {
                knownDurationMs = duration;
            }

            updateTimelineFromPosition(position, knownDurationMs);
            return;
        }

        if (pendingAutoPlay && selectedEpisode != null) {
            pendingAutoPlay = false;

            refreshPlaybackCatalog();
            service.selectEpisode(selectedEpisode);
            service.togglePlayPause();
            return;
        }

        if (knownEpisodes().isEmpty()) return;

        String sessionId = prefs.getString("session_episode_id", "");

        if (sessionId == null || sessionId.trim().isEmpty()) {
            sessionId = pendingRestoreEpisodeId;
        }

        Episode restoreEpisode = findEpisodeById(sessionId);

        if (restoreEpisode == null && selectedEpisode != null) {
            restoreEpisode = findEpisodeById(selectedEpisode.id);
        }

        if (restoreEpisode == null) return;

        long resumePosition = Math.max(
                0L,
                prefs.getLong("session_position_ms", 0L)
        );

        // Un rientro nell'app non e' un comando PLAY.
        // Il lettore puo' restare attivo in background: il ramo "active != null"
        // qui sopra lo preserva senza modificarne lo stato. Per una sessione
        // recuperata dopo la morte del processo, si ripristina solo la
        // puntata/posizione; la riproduzione si avvia soltanto premendo PLAY.
        selectedEpisode = restoreEpisode;
        selectedVisibleIndex = indexOfVisible(restoreEpisode);
        knownDurationMs = restoreEpisode.durationMs;

        updateSelectedUi(false);
        updateTimelineFromPosition(resumePosition, knownDurationMs);

        refreshPlaybackCatalog();
        service.restoreSession(
                restoreEpisode,
                resumePosition,
                false
        );
    }

    private void restoreUiState(Bundle savedInstanceState) {
        String savedEpisode;
        int savedPosition;

        if (savedInstanceState != null) {
            savedEpisode = savedInstanceState.getString(
                    "selected_episode_id",
                    prefs.getString("ui_selected_episode_id", "")
            );

            savedPosition = savedInstanceState.getInt(
                    "list_position",
                    prefs.getInt("ui_list_position", 0)
            );
        } else {
            savedEpisode = prefs.getString("ui_selected_episode_id", "");
            savedPosition = prefs.getInt("ui_list_position", 0);
        }

        pendingRestoreEpisodeId = savedEpisode == null ? "" : savedEpisode;
        pendingListPosition = Math.max(0, savedPosition);

    }

    private void persistUiState() {
        if (prefs == null) return;

        String selectedId =
                selectedEpisode != null && selectedEpisode.id != null
                        ? selectedEpisode.id
                        : "";

        int listPosition =
                episodeList != null
                        ? Math.max(0, episodeList.getFirstVisiblePosition())
                        : 0;

        prefs.edit()
                .putString("ui_selected_episode_id", selectedId)
                .putString("ui_search_query", searchQuery)
                .putInt("ui_list_position", listPosition)
                .apply();
    }

    private void restoreSelectionFromState() {
        if (knownEpisodes().isEmpty()) return;

        if (selectedEpisode != null && selectedEpisode.id != null) {
            Episode canonical = findEpisodeById(selectedEpisode.id);

            if (canonical != null) {
                selectedEpisode = canonical;
                selectedVisibleIndex = indexOfVisible(canonical);
                updateSelectedUi(false);
                return;
            }
        }

        String selectedId = prefs.getString("session_episode_id", "");

        if (selectedId == null || selectedId.trim().isEmpty()) {
            selectedId = pendingRestoreEpisodeId;
        }

        Episode restored = findEpisodeById(selectedId);

        if (restored == null) return;

        selectedEpisode = restored;
        selectedVisibleIndex = indexOfVisible(restored);
        knownDurationMs = restored.durationMs;

        updateSelectedUi(false);

        long savedPosition = Math.max(
                0L,
                prefs.getLong("session_position_ms", 0L)
        );

        updateTimelineFromPosition(savedPosition, knownDurationMs);
    }

    private Episode findEpisodeById(String id) {
        if (id == null || id.trim().isEmpty()) return null;

        for (Episode episode : knownEpisodes()) {
            if (episode != null
                    && episode.id != null
                    && episode.id.equals(id)) {
                return episode;
            }
        }

        return null;
    }

    /** Keep the compact player pinned and synchronized with the actual playback. */
    private void setPlayerExpanded(boolean expanded) {
        playerExpanded = expanded;
        if (playbackDetailsPanel != null) {
            playbackDetailsPanel.setVisibility(expanded ? View.VISIBLE : View.GONE);
        }
        if (miniExpandButton != null) {
            miniExpandButton.setImageResource(expanded
                    ? R.drawable.ic_chevron_down_art : R.drawable.ic_chevron_up_art);
            miniExpandButton.setContentDescription(expanded
                    ? "Riduci controlli completi" : "Espandi controlli completi");
        }
        if (prefs != null) prefs.edit().putBoolean("ui_player_expanded", expanded).apply();
    }

    /** Keep the catalog readable on narrow phones and short landscape screens. */
    private void adaptControlsToScreen() {
        Configuration config = getResources().getConfiguration();
        boolean compact = config.screenWidthDp < 380 || config.fontScale >= 1.25f;
        boolean shortScreen = config.screenHeightDp < 450;
        View artwork = findViewById(R.id.miniArtwork);
        if (artwork != null) {
            artwork.setVisibility(compact || shortScreen ? View.GONE : View.VISIBLE);
        }
        if (countText != null) {
            countText.setSingleLine(true);
            countText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        if (miniTitle != null) miniTitle.setSingleLine(true);
        if (shortScreen) {
            View root = findViewById(R.id.rootLayout);
            if (root != null) {
                int edge = (int) (6f * getResources().getDisplayMetrics().density + 0.5f);
                root.setPadding(edge, edge, edge, edge);
            }
        }
        updateFavoritesFilterButton();
        updateUnlistenedFilterButton();
        if (shortScreen && playerExpanded) {
            // Temporarily compact the landscape layout without overwriting the
            // user's remembered expanded setting for portrait orientation.
            playerExpanded = false;
            playbackDetailsPanel.setVisibility(View.GONE);
            miniExpandButton.setImageResource(R.drawable.ic_chevron_up_art);
            miniExpandButton.setContentDescription("Espandi controlli completi");
        }
    }

    private void updateMiniProgress(long positionMs, long durationMs) {
        miniPositionMs = Math.max(0L, positionMs);
        if (durationMs > 0L) miniDurationMs = durationMs;
        if (miniProgress != null && !miniSeeking) {
            miniProgress.setProgress(EpisodeProgress.thousandths(
                    miniPositionMs, miniDurationMs));
        }
        if (miniSubtitle != null && selectedEpisode != null && !miniSeeking) {
            miniSubtitle.setText(formatTime(miniPositionMs) + " / "
                    + formatTime(miniDurationMs)
                    + (miniPlaying ? " · In ascolto" : " · In pausa"));
        }
        if (adapter != null && selectedEpisode != null) {
            adapter.setCurrentPlayback(selectedEpisode.id, miniPositionMs, miniDurationMs);
        }
    }

    private void updateTimelineFromPosition(long positionMs, long durationMs) {
        long duration = Math.max(0L, durationMs);
        long position = Math.max(
                0L,
                duration > 0L
                        ? Math.min(positionMs, duration)
                        : positionMs
        );

        if (duration > 0L) {
            knownDurationMs = duration;
        }

        int progress =
                knownDurationMs > 0L
                        ? (int) Math.round(
                                (position / (double) knownDurationMs)
                                        * seekBar.getMax()
                        )
                        : 0;

        seekBar.setProgress(
                Math.max(
                        0,
                        Math.min(seekBar.getMax(), progress)
                )
        );

        currentTime.setText(formatTime(position));
        totalTime.setText(formatTime(knownDurationMs));
        updateMiniProgress(position, knownDurationMs);
    }

    private void postUi(Runnable action) {
        if (action == null || destroyed) return;

        MainActivity.this.runOnUiThread(() -> {
            if (destroyed || isFinishing()) return;
            action.run();
        });
    }

    private void restoreDownloadProgressIfNeeded() {
        if (prefs == null || destroyed) return;

        if (activeDownloadId < 0L) {
            activeDownloadId = prefs.getLong(
                    "active_download_id",
                    -1L
            );
        }

        if (activeDownloadId < 0L) return;

        downloadingEpisodeId = prefs.getString("active_download_episode_id", "");
        if (downloadingEpisodeId == null) downloadingEpisodeId = "";
        activeDownloadManager = (DownloadManager) getSystemService(
                DOWNLOAD_SERVICE
        );

        if (activeDownloadManager == null) return;

        refreshDownloadButtonState();
        updateOfflineBadges();
        downloadProgress.setVisibility(View.VISIBLE);
        downloadProgressText.setVisibility(View.VISIBLE);

        downloadHandler.removeCallbacks(downloadProgressPoller);
        downloadHandler.post(downloadProgressPoller);
    }

    private boolean showAstronomyPopupIfNeeded() {
        if (prefs == null || isFinishing() || destroyed) return false;

        AstronomyInfo.Summary info = AstronomyInfo.today();
        String lastShown = prefs.getString("astronomy_popup_last_date", "");

        if (info.dateKey.equals(lastShown)) return false;

        // Registriamo subito la giornata, così rotazioni o ricreazioni
        // dell'Activity non fanno comparire il popup due volte.
        prefs.edit()
                .putString("astronomy_popup_last_date", info.dateKey)
                .apply();

        String message =
                info.dateLabel + "\n\n"
                        + "☀  Alba: " + info.sunrise + "\n"
                        + "🌇  Tramonto: " + info.sunset + "\n\n"
                        + "🌙  " + info.moonPhase + "\n"
                        + "Illuminazione lunare: " + info.moonIllumination + "%";

        final int horizontalPadding = (int) (22 * getResources().getDisplayMetrics().density);
        final int topPadding = (int) (18 * getResources().getDisplayMetrics().density);
        final int bottomPadding = (int) (8 * getResources().getDisplayMetrics().density);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(getResources().getColor(R.color.panel, getTheme()));
        content.setPadding(horizontalPadding, topPadding, horizontalPadding, bottomPadding);

        TextView titleView = new TextView(this);
        titleView.setText("Saxa Rubra - Studi radiofonici della palazzina G - Centro Radiotelevisivo Biagio Agnes");
        titleView.setTextSize(20);
        int popupTextColor = getResources().getColor(R.color.textPrimary, getTheme());
        titleView.setTextColor(popupTextColor);
        titleView.setGravity(Gravity.START);
        titleView.setMaxLines(4);
        titleView.setSingleLine(false);
        titleView.setPadding(0, 0, 0, (int) (14 * getResources().getDisplayMetrics().density));
        content.addView(
                titleView,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                )
        );

        TextView messageView = new TextView(this);
        messageView.setText(message);
        messageView.setTextSize(16);
        messageView.setTextColor(popupTextColor);
        messageView.setLineSpacing(0, 1.12f);
        messageView.setGravity(Gravity.START);
        messageView.setSingleLine(false);
        content.addView(
                messageView,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                )
        );

        AlertDialog astronomyDialog = new AlertDialog.Builder(this)
                .setView(content)
                .setPositiveButton("OK", null)
                .create();

        astronomyDialog.setOnDismissListener(dialog -> {
            if (activityStarted && !destroyed && !isFinishing()) {
                showProverbPopupIfNeeded();
            }
        });

        astronomyDialog.setOnShowListener(dialog -> {
            Window window = astronomyDialog.getWindow();
            if (window != null) {
                DisplayMetrics metrics = getResources().getDisplayMetrics();

                // Il popup usa quasi tutta la larghezza disponibile,
                // lasciando un piccolo margine ai lati.
                int targetWidth = (int) (metrics.widthPixels * 0.94f);

                window.setLayout(
                        targetWidth,
                        WindowManager.LayoutParams.WRAP_CONTENT
                );
            }
        });

        astronomyDialog.show();
        try {
            astronomyDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setTextColor(getResources().getColor(R.color.accent, getTheme()));
        } catch (Exception ignored) {}
        return true;
    }

    private void showProverbPopupIfNeeded() {
        if (prefs == null || !activityStarted || destroyed || isFinishing()) return;

        AstronomyInfo.Summary today = AstronomyInfo.today();
        String lastShown = prefs.getString("proverb_popup_last_date", "");
        if (today.dateKey.equals(lastShown)) return;

        prefs.edit().putString("proverb_popup_last_date", today.dateKey).apply();

        float density = getResources().getDisplayMetrics().density;
        int horizontalPadding = (int) (22 * density);
        int verticalPadding = (int) (20 * density);
        int primary = getResources().getColor(R.color.textPrimary, getTheme());
        int secondary = getResources().getColor(R.color.textSecondary, getTheme());

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding);
        content.setBackgroundColor(getResources().getColor(R.color.panel, getTheme()));

        TextView title = new TextView(this);
        title.setText("📜 Il proverbio del giorno");
        title.setTextSize(21);
        title.setTextColor(primary);
        title.setPadding(0, 0, 0, (int) (16 * density));
        content.addView(title);

        TextView proverb = new TextView(this);
        proverb.setText("“" + ProverbOfDay.forDate(this, today.dateKey) + "”");
        proverb.setTextSize(19);
        proverb.setTextColor(primary);
        proverb.setLineSpacing(0, 1.15f);
        content.addView(proverb);

        TextView note = new TextView(this);
        note.setText("Un detto della tradizione popolare italiana");
        note.setTextSize(12);
        note.setTextColor(secondary);
        note.setPadding(0, (int) (18 * density), 0, 0);
        content.addView(note);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(content)
                .setPositiveButton("OK", null)
                .create();

        dialog.setOnShowListener(ignored -> {
            Window window = dialog.getWindow();
            if (window != null) {
                window.setLayout(
                        (int) (getResources().getDisplayMetrics().widthPixels * 0.94f),
                        WindowManager.LayoutParams.WRAP_CONTENT
                );
            }
            Button button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (button != null) {
                button.setTextColor(getResources().getColor(R.color.accent, getTheme()));
            }
        });
        dialog.show();
    }

    private void bindViews() {
        programSubtitle = findViewById(R.id.programSubtitle);
        tabSuccesso = findViewById(R.id.tabSuccesso);
        tabCento = findViewById(R.id.tabCento);
        tabRadioInComune = findViewById(R.id.tabRadioInComune);
        countText = findViewById(R.id.countText);
        selectedTitle = findViewById(R.id.selectedTitle);
        selectedMeta = findViewById(R.id.selectedMeta);
        currentTime = findViewById(R.id.currentTime);
        totalTime = findViewById(R.id.totalTime);
        volumeText = findViewById(R.id.volumeText);
        statusText = findViewById(R.id.statusText);
        playbackDetailsPanel = findViewById(R.id.playbackDetailsPanel);
        miniTitle = findViewById(R.id.miniTitle);
        miniSubtitle = findViewById(R.id.miniSubtitle);
        miniProgress = findViewById(R.id.miniProgress);
        miniPlayButton = findViewById(R.id.miniPlayButton);
        miniNextButton = findViewById(R.id.miniNextButton);
        miniExpandButton = findViewById(R.id.miniExpandButton);
        updateDownloadHint = findViewById(R.id.updateDownloadHint);
        episodeList = findViewById(R.id.episodeList);
        seekBar = findViewById(R.id.seekBar);
        volumeBar = findViewById(R.id.volumeBar);
        playButton = findViewById(R.id.playButton);
        previousButton = findViewById(R.id.previousButton);
        nextButton = findViewById(R.id.nextButton);
        shuffleButton = findViewById(R.id.shuffleButton);
        rewindButton = findViewById(R.id.rewindButton);
        forwardButton = findViewById(R.id.forwardButton);
        downloadButton = findViewById(R.id.downloadButton);
        openDownloadsButton = findViewById(R.id.openDownloadsButton);
        moreMenuButton = findViewById(R.id.moreMenuButton);
        searchPanel = findViewById(R.id.searchPanel);
        searchInput = findViewById(R.id.searchInput);
        clearSearchButton = findViewById(R.id.clearSearchButton);
        favoritesFilterButton = findViewById(R.id.favoritesFilterButton);
        unlistenedFilterButton = findViewById(R.id.unlistenedFilterButton);
        loadingProgress = findViewById(R.id.loadingProgress);
        downloadProgress = findViewById(R.id.downloadProgress);
        downloadProgressText = findViewById(R.id.downloadProgressText);
        liveAutoSwitch = findViewById(R.id.liveAutoSwitch);
    }

    private void configureUi() {
        configureSearch();
        tabSuccesso.setOnClickListener(v -> switchProgram(RadioProgram.SUCCESSO));
        tabCento.setOnClickListener(v -> switchProgram(RadioProgram.CENTO));
        tabRadioInComune.setOnClickListener(v -> switchProgram(RadioProgram.RADIO_IN_COMUNE));
        updateProgramTabs();
        moreMenuButton.setOnClickListener(v -> showMoreMenu());
        miniPlayButton.setOnClickListener(v -> playButton.performClick());
        miniNextButton.setOnClickListener(v -> nextButton.performClick());
        miniExpandButton.setOnClickListener(v -> setPlayerExpanded(!playerExpanded));
        miniProgress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (!fromUser || !miniSeeking || miniDurationMs <= 0L
                        || selectedEpisode == null) return;
                long preview = Math.round((value / (double) bar.getMax()) * miniDurationMs);
                miniSubtitle.setText(formatTime(preview) + " / "
                        + formatTime(miniDurationMs) + " · Scorri");
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {
                miniSeeking = miniDurationMs > 0L && selectedEpisode != null;
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (miniSeeking && miniDurationMs > 0L && bound && service != null
                        && selectedEpisode != null) {
                    Episode active = service.getCurrentEpisode();
                    if (active != null && selectedEpisode.id.equals(active.id)) {
                        long target = Math.round(
                                (bar.getProgress() / (double) bar.getMax()) * miniDurationMs);
                        service.seekTo(target);
                        updateTimelineFromPosition(target, miniDurationMs);
                    } else {
                        toast("Avvia la puntata prima di spostare la posizione.");
                    }
                }
                miniSeeking = false;
                updateMiniProgress(miniPositionMs, miniDurationMs);
            }
        });
        setPlayerExpanded(playerExpanded);
        adaptControlsToScreen();
        liveAutoSwitch.setChecked(LiveRadioScheduler.enabled(this));
        updateLiveRadioHint();
        liveAutoSwitch.setOnCheckedChangeListener((button, enabled) -> {
            if (syncingLiveSwitch) return;
            // OFF arresta subito; ON durante la trasmissione riparte subito.
            LiveRadioScheduler.setEnabled(this, enabled);
            updateLiveRadioHint();
            if (enabled && !LiveRadioScheduler.canSchedulePrecisely(this)) {
                new AlertDialog.Builder(this)
                        .setTitle("Consenti avvio alle 05:35")
                        .setMessage("Android richiede l'autorizzazione 'Sveglie e promemoria' " +
                                "per avviare Rai Radio 1 puntualmente anche a schermo bloccato. " +
                                "Senza il permesso l'orario potrebbe non essere rispettato.")
                        .setPositiveButton("Apri impostazioni", (dialog, which) -> {
                            try {
                                Intent settings = new Intent(
                                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                                settings.setData(Uri.parse("package:" + getPackageName()));
                                startActivity(settings);
                            } catch (Exception e) {
                                toast("Apri Impostazioni > App > Sveglie e promemoria.");
                            }
                        })
                        .setNegativeButton("Non ora", null)
                        .show();
            }
        });
        adapter = new EpisodeAdapter(this, new EpisodeAdapter.FavoriteHandler() {
            @Override public boolean isFavorite(Episode episode) {
                return MainActivity.this.isFavorite(episode);
            }

            @Override public boolean isListened(Episode episode) {
                return MainActivity.this.isListened(episode);
            }

            @Override public long savedPositionMs(Episode episode) {
                if (episode == null || episode.id == null) return 0L;
                long fallback = episode.id.equals(prefs.getString("session_episode_id", ""))
                        ? prefs.getLong("session_position_ms", 0L) : 0L;
                long position = Math.max(0L, prefs.getLong(
                        "episode_resume_ms_" + episode.id, fallback));
                return episode.durationMs > 0L
                        && position >= episode.durationMs - 1500L ? 0L : position;
            }

            @Override public void toggleFavorite(Episode episode) {
                MainActivity.this.toggleFavorite(episode);
            }

            @Override public void showDetails(Episode episode) {
                MainActivity.this.showEpisodeDetails(episode);
            }
        });
        episodeList.setAdapter(adapter);

        episodeList.setOnItemLongClickListener((parent, view, position, id) -> {
            if (!bound || service == null) {
                toast("Motore audio non ancora pronto.");
                return true;
            }
            final Episode chosen = adapter.getEpisode(position);
            new AlertDialog.Builder(this)
                    .setTitle(chosen.title)
                    .setItems(new String[]{
                                    "Aggiungi alla coda",
                                    "Riproduci come prossimo",
                                    "Riproduci subito"},
                            (dialog, which) -> {
                                if (which == 2) {
                                    service.removeFromUpNextById(chosen.id);
                                    playEpisodeFromAutoMode(chosen);
                                } else {
                                    boolean added = service.enqueueUpNext(chosen, which == 1);
                                    toast(added
                                            ? (which == 1 ? "Impostata come prossima puntata"
                                                    : "Aggiunta alla coda")
                                            : "Puntata già in coda o coda piena");
                                }
                                refreshMoreMenuState();
                            })
                    .setNegativeButton("Annulla", null)
                    .show();
            return true;
        });

        episodeList.setOnItemClickListener((parent, view, position, id) -> {
            selectedVisibleIndex = position;
            selectedEpisode = adapter.getEpisode(position);
            // The service notifies onEpisode asynchronously. Mark this
            // intentional tap so its callback does not reposition the catalog.
            recentTapEpisodeId = selectedEpisode.id == null ? "" : selectedEpisode.id;
            recentTapExpiresAtMs = android.os.SystemClock.elapsedRealtime() + 10_000L;
            pendingRestoreEpisodeId = selectedEpisode.id;
            // Important: a new episode always owns a fresh timeline. The old
            // episode position must never leak into the new selection.
            knownDurationMs = selectedEpisode.durationMs;
            seekBar.setProgress(0);
            currentTime.setText("0:00");
            totalTime.setText(formatTime(knownDurationMs));
            updateSelectedUi(true);
            if (bound) {
                refreshPlaybackCatalog();
                service.selectEpisode(selectedEpisode);
                service.togglePlayPause();
            } else {
                pendingAutoPlay = true;
                setStatus("Motore audio in avvio…", true);
            }
        });

        updateFavoritesFilterButton();
        favoritesFilterButton.setOnClickListener(v -> {
            favoritesOnly = !favoritesOnly;
            prefs.edit().putBoolean("favorites_only", favoritesOnly).apply();
            updateFavoritesFilterButton();
            applyFilter();
        });

        updateUnlistenedFilterButton();
        unlistenedFilterButton.setOnClickListener(v -> {
            unlistenedOnly = !unlistenedOnly;
            prefs.edit().putBoolean("unlistened_only", unlistenedOnly).apply();
            updateUnlistenedFilterButton();
            applyFilter();
        });

        playButton.setOnClickListener(v -> {
            if (selectedEpisode == null) {
                toast("Seleziona prima una puntata.");
                return;
            }
            if (!bound) {
                toast("Motore audio non ancora pronto.");
                return;
            }
            Episode active = service.getCurrentEpisode();
            if (active == null || !active.id.equals(selectedEpisode.id)) {
                refreshPlaybackCatalog();
                service.selectEpisode(selectedEpisode);
            }
            service.togglePlayPause();
        });

        rewindButton.setOnClickListener(v -> { if (bound) service.seekBy(-30000); });
        forwardButton.setOnClickListener(v -> { if (bound) service.seekBy(30000); });
        previousButton.setOnClickListener(v -> changeEpisode(-1, true));
        nextButton.setOnClickListener(v -> {
            if (bound && service != null) {
                service.skipToNext();
                refreshMoreMenuState();
            } else {
                changeEpisode(1, true);
            }
        });

        refreshMoreMenuState();

        updateShuffleButton();
        shuffleButton.setOnClickListener(v -> {
            shuffleEnabled = !shuffleEnabled;

            prefs.edit()
                    .putBoolean("shuffle_enabled", shuffleEnabled)
                    .apply();

            updateShuffleButton();

            if (bound && service != null) {
                service.setShuffleEnabled(shuffleEnabled);
                if (shuffleEnabled && catalogLoaded) {
                    service.setQueue(
                            shuffleEnabled ? visibleEpisodes : allEpisodes, shuffleEnabled);
                } else if (selectedEpisode != null
                        && !currentProgram.equals(selectedEpisode.program)) {
                    RaiClient.Catalog playback = loadedCatalogs.get(selectedEpisode.program);
                    if (playback != null) service.setQueue(playback.episodes, false);
                } else {
                    refreshPlaybackCatalog();
                }
            }

            if (shuffleEnabled) {
                playRandomEpisode(true);
            } else {
                toast("Shuffle disattivato · alla fine partirà la puntata successiva");
            }
        });

        // Guaranteed click-to-seek: touching anywhere on the bar immediately
        // moves the thumb there; dragging still works normally.
        seekBar.setOnTouchListener((v, event) -> {
            if (knownDurationMs <= 0) return false;
            float x = Math.max(0, Math.min(event.getX(), seekBar.getWidth()));
            int progress = seekBar.getWidth() <= 0 ? 0 : Math.round((x / seekBar.getWidth()) * seekBar.getMax());
            long target = Math.round((progress / (double) seekBar.getMax()) * knownDurationMs);
            if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
                userSeeking = true;
                seekBar.setProgress(progress);
                currentTime.setText(formatTime(target));
                return true;
            }
            if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                seekBar.setProgress(progress);
                currentTime.setText(formatTime(target));
                if (bound) service.seekTo(target);
                userSeeking = false;
                return true;
            }
            return true;
        });

        int savedVolume = prefs.getInt("volume", 85);
        volumeBar.setProgress(savedVolume);
        volumeText.setText(savedVolume + "%");
        volumeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                volumeText.setText(progress + "%");
                if (bound) service.setVolumePercent(progress);
                if (fromUser) prefs.edit().putInt("volume", progress).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        downloadButton.setOnClickListener(v -> startDownload(selectedEpisode));
        openDownloadsButton.setOnClickListener(v -> openEpisodeDownloads());
    }

    /**
     * Keep search out of sight until requested, with a dedicated clear icon.
     * Closing it always clears the query so no invisible filter persists.
     */
    private void configureSearch() {
        searchPanel.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
        searchInput.setText(searchQuery);
        searchInput.setSelection(searchInput.length());
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s.toString().trim();
                prefs.edit().putString("ui_search_query", searchQuery).apply();
                searchHandler.removeCallbacks(filterSearchTask);
                searchHandler.postDelayed(filterSearchTask, 180L);
                clearSearchButton.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        clearSearchButton.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
        clearSearchButton.setOnClickListener(v -> searchInput.setText(""));
    }

    private void toggleSearchPanel() {
        if (searchPanel.getVisibility() == View.VISIBLE) {
            searchInput.setText("");
            searchInput.clearFocus();
            searchPanel.setVisibility(View.GONE);
            InputMethodManager input = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (input != null) input.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        } else {
            searchPanel.setVisibility(View.VISIBLE);
            searchInput.requestFocus();
            InputMethodManager input = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (input != null) input.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
        }
        refreshMoreMenuState();
    }

    private List<Episode> knownEpisodes() {
        List<Episode> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (RaiClient.Catalog catalog : loadedCatalogs.values()) {
            for (Episode episode : catalog.episodes) {
                if (ids.add(episode.id)) result.add(episode);
            }
        }
        return result;
    }

    /** Browsing a different archive must not replace the active audio queue. */
    private void refreshPlaybackCatalog() {
        if (!bound || service == null || loadedCatalogs.isEmpty()) return;
        service.setFullCatalog(knownEpisodes());
        String playbackProgram = selectedEpisode == null ? currentProgram : selectedEpisode.program;
        if (playbackProgram.equals(currentProgram) && catalogLoaded) {
            service.setQueue(
                    shuffleEnabled ? visibleEpisodes : allEpisodes, shuffleEnabled);
        } else if (!playbackProgram.equals(service.getQueueProgram())) {
            // Merely opening the other tab must not overwrite the active queue.
            RaiClient.Catalog playback = loadedCatalogs.get(playbackProgram);
            if (playback != null) service.setQueue(playback.episodes, shuffleEnabled);
        }
    }

    private void updateProgramTabs() {
        Button[] tabs = {tabSuccesso, tabCento, tabRadioInComune};
        String[] programs = RadioProgram.all();
        for (int i = 0; i < tabs.length; i++) {
            boolean active = programs[i].equals(currentProgram);
            tabs[i].setSelected(active);
            tabs[i].setBackgroundResource(active ? R.drawable.shuffle_active_bg : R.drawable.button_bg);
            tabs[i].setTextColor(getResources().getColor(active
                    ? R.color.headerText : R.color.textPrimary, getTheme()));
        }
        programSubtitle.setText(RadioProgram.title(currentProgram));
    }

    private void switchProgram(String program) {
        program = RadioProgram.normalize(program);
        if (program.equals(currentProgram)) {
            RaiClient.Catalog catalog = loadedCatalogs.get(program);
            if ((!catalogLoaded || (catalog != null && !catalog.warning.isEmpty()))
                    && !loadingPrograms.contains(program)) loadCatalog(true);
            return;
        }
        tabPositions.put(currentProgram, episodeList.getFirstVisiblePosition());
        View first = episodeList.getChildAt(0);
        tabOffsets.put(currentProgram, first == null ? 0 : first.getTop());
        currentProgram = program;
        archiveYear = "";
        prefs.edit().putString("catalog_program", program).apply();
        pendingListPosition = tabPositions.containsKey(program) ? tabPositions.get(program) : 0;
        updateProgramTabs();
        catalogLoaded = false;
        allEpisodes.clear();
        visibleEpisodes.clear();
        adapter.setItems(visibleEpisodes);
        countText.setText("Catalogo");
        selectedVisibleIndex = -1;
        loadCatalog(false);
    }

    private void loadCatalog(boolean forceNetwork) {
        requestCatalog(currentProgram, forceNetwork);
    }

    private void requestCatalog(String program, boolean forceNetwork) {
        if (destroyed) return;
        if (program.equals(currentProgram)) setStatus("Aggiorno il catalogo…", true);
        if (!forceNetwork) {
            RaiClient.Catalog memoryCache = loadedCatalogs.get(program);
            synchronized (CATALOG_CACHE_LOCK) {
                Long at = catalogCacheTimes.get(program);
                if (memoryCache == null && at != null
                        && System.currentTimeMillis() - at < CATALOG_CACHE_MS)
                    memoryCache = catalogCache.get(program);
            }
            if (memoryCache != null && memoryCache.warning.isEmpty()) {
                receiveCatalog(program, memoryCache, "Catalogo ripristinato");
                return;
            }
        }
        if (!loadingPrograms.add(program)) return;
        catalogIo.execute(() -> {
            try {
                RaiClient.Catalog catalog = RaiClient.loadCatalog(program);
                synchronized (CATALOG_CACHE_LOCK) {
                    if (catalog.warning.isEmpty()) {
                        catalogCache.put(program, catalog);
                        catalogCacheTimes.put(program, System.currentTimeMillis());
                    }
                }
                // The daily notification still belongs exclusively to Successo.
                if (RadioProgram.SUCCESSO.equals(program)) {
                    EpisodeWatchState.markLatestSeen(getApplicationContext(), catalog.episodes);
                }
                postUi(() -> {
                    loadingPrograms.remove(program);
                    receiveCatalog(program, catalog, "Catalogo aggiornato");
                });
            } catch (Exception e) {
                postUi(() -> {
                    loadingPrograms.remove(program);
                    if (program.equals(currentProgram)) {
                        setStatus("Errore catalogo: " + message(e) + " · Tocca la scheda per riprovare", false);
                    }
                });
            }
        });
    }

    private void receiveCatalog(String program, RaiClient.Catalog catalog, String status) {
        if (catalog == null || destroyed) return;
        loadedCatalogs.put(program, catalog);
        if (program.equals(currentProgram)) {
            allEpisodes.clear();
            allEpisodes.addAll(catalog.episodes);
            catalogLoaded = true;
            programSubtitle.setText(catalog.title);
            if (selectedEpisode == null) restoreSelectionFromState();
            applyFilter();
            int position = Math.min(pendingListPosition, Math.max(0, visibleEpisodes.size()-1));
            if (!visibleEpisodes.isEmpty()) {
                Integer offset = tabOffsets.get(program);
                episodeList.setSelectionFromTop(position, offset == null ? 0 : offset);
            }
            pendingListPosition = 0;
            setStatus(catalog.warning.isEmpty() ? status : catalog.warning, false);
        } else if (selectedEpisode == null) {
            restoreSelectionFromState();
        }
        synchronizePlaybackService();
        refreshOfflineLibraryState();
    }

    private void applyFilter() {
        visibleEpisodes.clear();

        for (Episode e : allEpisodes) {
            if (!archiveYear.isEmpty() && (e.dateIso == null || !e.dateIso.startsWith(archiveYear + "-"))) continue;
            if (favoritesOnly && !isFavorite(e)) continue;
            if (unlistenedOnly && isListened(e)) continue;
            if (!EpisodeSearch.matches(e, searchQuery)) continue;

            visibleEpisodes.add(e);
        }

        EpisodeSort.sort(visibleEpisodes, sortMode, episode -> {
            if (episode == null || episode.id == null) return 0;
            if (isListened(episode)) return 100;
            long position = Math.max(0L, prefs.getLong(
                    "episode_resume_ms_" + episode.id, 0L));
            return EpisodeProgress.percent(position, episode.durationMs);
        });
        adapter.setItems(visibleEpisodes);

        int favoriteCount = 0;
        int listenedCount = 0;
        for (Episode e : allEpisodes) {
            if (isFavorite(e)) favoriteCount++;
            if (isListened(e)) listenedCount++;
        }

        if (!searchQuery.isEmpty()) {
            countText.setText(visibleEpisodes.size()
                    + (visibleEpisodes.size() == 1 ? " risultato" : " risultati"));
        } else if (favoritesOnly || unlistenedOnly) {
            String filterLabel;
            if (favoritesOnly && unlistenedOnly) {
                filterLabel = " preferite e non ascoltate";
            } else if (favoritesOnly) {
                filterLabel = visibleEpisodes.size() == 1 ? " preferita" : " preferite";
            } else {
                filterLabel = visibleEpisodes.size() == 1 ? " non ascoltata" : " non ascoltate";
            }

            countText.setText(
                    visibleEpisodes.size()
                            + filterLabel
            );
        } else {
            countText.setText(
                    visibleEpisodes.size()
                            + " puntate"
                            + "  ·  "
                            + favoriteCount
                            + (favoriteCount == 1 ? " preferita" : " preferite")
                            + "  ·  "
                            + listenedCount
                            + (listenedCount == 1 ? " ascoltata" : " ascoltate")
            );
        }

        selectedVisibleIndex = indexOfVisible(selectedEpisode);
        updateFavoritesFilterButton();
        updateUnlistenedFilterButton();
        // Keep the service's shuffle pool identical to the filtered list.
        // Changing a filter never restarts the player or clears the filter.
        refreshPlaybackCatalog();
    }

    private boolean isFavorite(Episode episode) {
        return episode != null
                && episode.id != null
                && favoriteIds.contains(episode.id);
    }


    private boolean isListened(Episode episode) {
        return episode != null
                && episode.id != null
                && listenedIds.contains(episode.id);
    }

    private void toggleFavorite(Episode episode) {
        if (episode == null || episode.id == null || episode.id.trim().isEmpty()) return;

        boolean nowFavorite;
        if (favoriteIds.contains(episode.id)) {
            favoriteIds.remove(episode.id);
            nowFavorite = false;
        } else {
            favoriteIds.add(episode.id);
            nowFavorite = true;
        }

        prefs.edit()
                .putStringSet("favorite_episode_ids", new HashSet<>(favoriteIds))
                .apply();

        if (favoritesOnly) {
            applyFilter();
        } else {
            adapter.notifyDataSetChanged();
            applyFilter();
        }

        toast(nowFavorite ? "Aggiunta ai preferiti ★" : "Rimossa dai preferiti");
    }

    private void updateFavoritesFilterButton() {
        if (favoritesFilterButton == null) return;
        boolean compact = getResources().getConfiguration().screenWidthDp < 360
                || getResources().getConfiguration().fontScale >= 1.25f;
        favoritesFilterButton.setText(compact
                ? (favoritesOnly ? "★" : "☆")
                : (favoritesOnly ? "★ Preferite" : "☆ Tutte"));
        favoritesFilterButton.setContentDescription(
                favoritesOnly
                        ? "Mostra tutte le puntate"
                        : "Mostra solo le puntate preferite"
        );
        favoritesFilterButton.setBackgroundResource(
                favoritesOnly ? R.drawable.shuffle_active_bg : R.drawable.button_bg);
        favoritesFilterButton.setTextColor(getResources().getColor(
                favoritesOnly ? R.color.headerText : R.color.textPrimary, getTheme()));
    }

    private void updateUnlistenedFilterButton() {
        if (unlistenedFilterButton == null) return;

        boolean compact = getResources().getConfiguration().screenWidthDp < 360
                || getResources().getConfiguration().fontScale >= 1.25f;
        unlistenedFilterButton.setText(compact
                ? (unlistenedOnly ? "✓ Nuove" : "○ Nuove")
                : (unlistenedOnly ? "✓ Non ascoltate" : "○ Non ascoltate"));
        unlistenedFilterButton.setContentDescription(
                unlistenedOnly
                        ? "Disattiva il filtro delle puntate non ascoltate"
                        : "Mostra solo le puntate non ancora ascoltate"
        );

        if (unlistenedOnly) {
            unlistenedFilterButton.setBackgroundResource(R.drawable.shuffle_active_bg);
            unlistenedFilterButton.setTextColor(
                    getResources().getColor(R.color.headerText, getTheme())
            );
        } else {
            unlistenedFilterButton.setBackgroundResource(R.drawable.button_bg);
            unlistenedFilterButton.setTextColor(
                    getResources().getColor(R.color.textPrimary, getTheme())
            );
        }
    }

    /** Sorting changes only the catalog view; active playback and the queue remain intact. */
    private void showCatalogSortOptions() {
        new AlertDialog.Builder(this)
                .setTitle("Ordina catalogo")
                .setSingleChoiceItems(EpisodeSort.LABELS, sortMode, (dialog, which) -> {
                    sortMode = EpisodeSort.validMode(which);
                    prefs.edit().putInt("catalog_sort_mode", sortMode).apply();
                    dialog.dismiss();
                    if (catalogLoaded) {
                        applyFilter();
                        episodeList.setSelection(0);
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    /** Description and actions are in an on-demand panel, never an extra catalog row. */
    private void showEpisodeDetails(Episode episode) {
        if (episode == null || destroyed || isFinishing()) return;
        int padding = (int) (18f * getResources().getDisplayMetrics().density + 0.5f);
        TextView details = new TextView(this);
        details.setTextColor(getResources().getColor(R.color.textPrimary, getTheme()));
        details.setTextSize(15f);
        details.setPadding(padding, padding, padding, padding);
        details.setTextIsSelectable(true);
        String date = episode.dateDisplay == null ? "" : episode.dateDisplay;
        String duration = episode.durationMs > 0L
                ? formatTime(episode.durationMs) : "Non indicata";
        String number = episode.episodeNumber > 0
                ? "Puntata n. " + episode.episodeNumber + "\n" : "";
        long position = episode.id == null ? 0L : Math.max(0L,
                prefs.getLong("episode_resume_ms_" + episode.id, 0L));
        String progress = isListened(episode) ? "Ascoltata"
                : (position > 0L ? formatTime(position) + " · "
                + EpisodeProgress.percent(position, episode.durationMs) + "%" : "Da ascoltare");
        String description = episode.description == null
                || episode.description.trim().isEmpty()
                ? "Descrizione non disponibile." : episode.description.trim();
        details.setText(number + "Data: " + date + "\nDurata: " + duration
                + "\nAvanzamento: " + progress
                + (episode.id != null && offlineEpisodeIds.contains(episode.id)
                ? "\n✓ Disponibile offline" : "")
                + "\n\n" + description);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(details);
        new AlertDialog.Builder(this)
                .setTitle(episode.title)
                .setView(scroll)
                .setPositiveButton("Ascolta", (dialog, which) -> {
                    Episode current = bound && service != null
                            ? service.getCurrentEpisode() : null;
                    if (current != null && service.isPlaying()
                            && episode.id != null && episode.id.equals(current.id)) {
                        toast("Puntata già in ascolto");
                    } else {
                        playEpisodeFromAutoMode(episode);
                    }
                })
                .setNeutralButton("Scarica", (dialog, which) -> startDownload(episode))
                .setNegativeButton("Chiudi", null)
                .show();
    }

    private void showPlaybackHistory() {
        if (!bound || service == null) {
            toast("Motore audio non ancora pronto.");
            return;
        }
        if (!catalogLoaded) {
            toast("Attendi il caricamento del catalogo.");
            return;
        }
        final List<PlaybackHistory.Entry> records = service.getRecentHistory();
        if (records.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Ascoltate di recente")
                    .setMessage("La cronologia è vuota. Compariranno qui le puntate "
                            + "che hai effettivamente avviato, anche in background.")
                    .setPositiveButton("Chiudi", null)
                    .show();
            return;
        }

        SimpleDateFormat dateFormat =
                new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY);
        String[] names = new String[records.size()];
        for (int i = 0; i < records.size(); i++) {
            PlaybackHistory.Entry item = records.get(i);
            Episode ep = findEpisodeById(item.episodeId);
            String title = ep == null ? "Puntata non più disponibile" : ep.title;
            long resumeMs = ep == null ? 0L : service.getSavedEpisodePosition(ep);
            String progress = resumeMs >= 1000L
                    ? " · Riprendi da " + formatTime(resumeMs) : "";
            names[i] = title + "\n" + dateFormat.format(new Date(item.playedAtMs))
                    + progress;
        }

        new AlertDialog.Builder(this)
                .setTitle("Ascoltate di recente · " + records.size())
                .setItems(names, (dialog, index) ->
                        showHistoryEntryActions(records.get(index).episodeId))
                .setNeutralButton("Svuota", (dialog, which) -> {
                    new AlertDialog.Builder(this)
                            .setTitle("Cancellare la cronologia?")
                            .setMessage("La coda, i preferiti e i punti d'ascolto "
                                    + "resteranno invariati.")
                            .setPositiveButton("Cancella", (d, w) -> {
                                if (bound && service != null) {
                                    service.clearPlayHistory();
                                    toast("Cronologia cancellata");
                                }
                            })
                            .setNegativeButton("Annulla", null)
                            .show();
                })
                .setNegativeButton("Chiudi", null)
                .show();
    }

    private void showHistoryEntryActions(String episodeId) {
        if (!bound || service == null) return;
        Episode ep = findEpisodeById(episodeId);
        final String[] options = ep == null
                ? new String[]{"Rimuovi dalla cronologia"}
                : new String[]{"Riprendi ascolto", "Aggiungi alla coda",
                        "Rimuovi dalla cronologia"};

        new AlertDialog.Builder(this)
                .setTitle(ep == null ? "Puntata non disponibile" : ep.title)
                .setItems(options, (dialog, selected) -> {
                    if (ep == null || selected == 2) {
                        service.removeFromPlayHistory(episodeId);
                        showPlaybackHistory();
                    } else if (selected == 0) {
                        playEpisodeFromAutoMode(ep);
                    } else {
                        if (service.enqueueUpNext(ep, false)) {
                            toast("Aggiunta alla coda");
                        } else {
                            toast("Puntata già in coda o coda piena");
                        }
                        refreshMoreMenuState();
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    private void showSleepTimerOptions() {
        if (!bound || service == null) {
            toast("Motore audio non ancora pronto.");
            return;
        }
        boolean active = service.isSleepTimerActive();
        String[] choices = active
                ? new String[]{"15 minuti", "30 minuti", "45 minuti",
                        "60 minuti", "90 minuti", "Alla fine della puntata",
                        "Disattiva timer"}
                : new String[]{"15 minuti", "30 minuti", "45 minuti",
                        "60 minuti", "90 minuti", "Alla fine della puntata"};
        String title = "Timer sonno";
        if (service.isSleepTimerUntilEpisodeEnd()) {
            title += " · fine puntata";
        } else if (service.isSleepTimerActive()) {
            long remaining = service.getSleepTimerRemainingMs();
            title += " · " + (Math.max(0L, remaining) + 59999L) / 60000L + " min";
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(choices, (dialog, index) -> {
                    if (index < 5) {
                        int[] minutes = {15, 30, 45, 60, 90};
                        service.startSleepTimer(minutes[index]);
                    } else if (index == 5) {
                        if (!service.sleepAfterCurrentEpisode()) {
                            toast("Seleziona prima una puntata.");
                        }
                    } else {
                        service.cancelSleepTimer();
                    }
                    refreshMoreMenuState();
                })
                .setNegativeButton("Chiudi", null)
                .show();
    }

    /** A single overflow menu for secondary player actions. */
    private void showMoreMenu() {
        if (moreMenuButton == null || destroyed) return;
        PopupMenu menu = new PopupMenu(this, moreMenuButton);
        menu.setGravity(Gravity.END);
        String searchLabel = searchPanel.getVisibility() == View.VISIBLE
                ? "⌕ Chiudi ricerca" : "⌕ Cerca puntate";
        // Sections: Catalogo, Riproduzione, App. Dividers on Android 9+.
        if (Build.VERSION.SDK_INT >= 28) {
            menu.getMenu().setGroupDividerEnabled(true);
        }
        menu.getMenu().add(1, MENU_SEARCH, 0, searchLabel);
        menu.getMenu().add(1, MENU_HISTORY, 1, "◷ Cronologia d'ascolto");
        menu.getMenu().add(1, MENU_SORT, 2,
                "⇅ Ordina: " + EpisodeSort.label(sortMode));

        int queued = bound && service != null ? service.getUpNextIds().size() : 0;
        menu.getMenu().add(2, MENU_QUEUE, 2,
                "☷ Coda di riproduzione" + (queued > 0 ? " (" + queued + ")" : ""));

        String sleepLabel = "☾ Timer sonno";
        if (bound && service != null && service.isSleepTimerActive()) {
            if (service.isSleepTimerUntilEpisodeEnd()) {
                sleepLabel += " · fine puntata";
            } else {
                long remaining = service.getSleepTimerRemainingMs();
                sleepLabel += " · " + Math.max(1L,
                        (remaining + 59_999L) / 60_000L) + " min";
            }
        }
        menu.getMenu().add(2, MENU_SLEEP, 3, sleepLabel);
        menu.getMenu().add(3, MENU_UPDATE, 4, "↻ Controlla aggiornamenti");
        menu.getMenu().add(3, MENU_INFO, 5, "ⓘ Info sulle trasmissioni");
        menu.getMenu().add(1, MENU_ARCHIVE, 6, "Archivio e raccolte");
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case MENU_SEARCH:
                    toggleSearchPanel();
                    return true;
                case MENU_QUEUE:
                    showUpNextQueue();
                    return true;
                case MENU_SLEEP:
                    showSleepTimerOptions();
                    return true;
                case MENU_HISTORY:
                    showPlaybackHistory();
                    return true;
                case MENU_SORT:
                    showCatalogSortOptions();
                    return true;
                case MENU_ARCHIVE:
                    showArchiveTools();
                    return true;
                case MENU_INFO:
                    showProgramInfo();
                    return true;
                case MENU_UPDATE:
                    UpdateChecker.check(this, prefs, true);
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
    }

    private void showArchiveTools() {
        new AlertDialog.Builder(this).setTitle("Archivio e raccolte")
                .setItems(new String[]{"Filtro per annata", "Ricerca globale", "Statistiche archivio", "Verifica archivio"}, (d, i) -> {
                    if (i == 0) showYearFilter();
                    else if (i == 1) showGlobalSearch();
                    else showArchiveReport(i == 3);
                }).setPositiveButton("Chiudi", null).show();
    }

    private void showYearFilter() {
        java.util.TreeSet<String> years = new java.util.TreeSet<>(java.util.Collections.reverseOrder());
        for (Episode e : allEpisodes) {
            if (e.dateIso != null && e.dateIso.matches("\\d{4}-.*")) years.add(e.dateIso.substring(0, 4));
        }
        java.util.List<String> labels = new ArrayList<>();
        labels.add("Tutte le annate");
        labels.addAll(years);
        new AlertDialog.Builder(this).setTitle("Filtro per annata")
                .setSingleChoiceItems(labels.toArray(new String[0]), archiveYear.isEmpty() ? 0 : labels.indexOf(archiveYear), (d, i) -> {
                    archiveYear = i == 0 ? "" : labels.get(i);
                    applyFilter();
                    d.dismiss();
                }).setNegativeButton("Annulla", null).show();
    }

    private void showGlobalSearch() {
        android.widget.EditText query = new android.widget.EditText(this);
        query.setSingleLine(true);
        query.setHint("Personaggio, argomento, titolo");
        new AlertDialog.Builder(this).setTitle("Ricerca nei tre programmi").setView(query)
                .setPositiveButton("Cerca", (d, w) -> {
                    String globalQuery = query.getText().toString().trim();
                    if (globalQuery.isEmpty()) return;
                    List<Episode> results = new ArrayList<>();
                    for (Episode e : knownEpisodes()) if (EpisodeSearch.matches(e, globalQuery)) results.add(e);
                    results.sort((a,b) -> String.valueOf(b.dateIso).compareTo(String.valueOf(a.dateIso)));
                    String[] labels = new String[results.size()];
                    for (int i=0;i<results.size();i++) {
                        Episode e=results.get(i);
                        labels[i]=RadioProgram.tabTitle(e.program)+" · "+e.dateDisplay+"\\n"+e.title;
                    }
                    new AlertDialog.Builder(this).setTitle("Risultati: "+results.size()+" · cataloghi caricati: "+loadedCatalogs.size()+"/3")
                            .setItems(labels,(dialog,index)->showEpisodeDetails(results.get(index)))
                            .setPositiveButton("Chiudi",null).show();
                }).setNegativeButton("Annulla",null).show();
    }

    private void showArchiveReport(boolean integrity) {
        StringBuilder report = new StringBuilder();
        for (String program : RadioProgram.all()) {
            report.append(RadioProgram.title(program)).append("\\n");
            RaiClient.Catalog catalog = loadedCatalogs.get(program);
            if (catalog == null) { report.append("Catalogo non caricato\\n\\n"); continue; }
            int listened=0, favorites=0, missing=0, duplicates=0;
            long duration=0;
            java.util.Set<String> ids=new java.util.HashSet<>();
            for (Episode e:catalog.episodes) {
                if (isListened(e)) { listened++; duration+=Math.max(0L,e.durationMs); }
                if (isFavorite(e)) favorites++;
                if (!ids.add(e.id)) duplicates++;
                if ((e.audioUrl==null||e.audioUrl.isEmpty()) && (e.downloadUrl==null||e.downloadUrl.isEmpty()) && (e.webUrl==null||e.webUrl.isEmpty())) missing++;
            }
            report.append(catalog.episodes.size()).append(" puntate\\n");
            if (integrity) {
                report.append("ID duplicati: ").append(duplicates).append("\\nSenza riferimenti audio o pagina: ").append(missing).append("\\n");
                if (!catalog.warning.isEmpty()) report.append(catalog.warning).append("\\n");
            } else report.append("Completate: ").append(listened).append("\\nPreferite: ").append(favorites).append("\\nDurata delle completate: ").append(duration/3600000).append(" h ").append((duration/60000)%60).append(" min\\n");
            report.append("\\n");
        }
        if (integrity) report.append("Controllo dei metadati locali; non verifica la raggiungibilità dei file audio.");
        new AlertDialog.Builder(this).setTitle(integrity?"Verifica archivio":"Statistiche archivio").setMessage(report.toString()).setPositiveButton("Chiudi",null).show();
    }

    private void showProgramInfo() {
        String[] programs = RadioProgram.all();
        String[] titles = new String[programs.length];
        for (int i = 0; i < programs.length; i++) titles[i] = RadioProgram.title(programs[i]);
        new AlertDialog.Builder(this)
                .setTitle("Info sulle trasmissioni")
                .setItems(titles, (dialog, index) -> showProgramCredits(programs[index]))
                .setPositiveButton("Chiudi", null)
                .show();
    }

    private void showProgramCredits(String program) {
        String message = ProgramCredits.description(program);
        new AlertDialog.Builder(this)
                .setTitle(RadioProgram.title(program))
                .setMessage(message)
                .setNeutralButton("Fonte Rai", (d, w) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse(ProgramCredits.source(program))));
                    } catch (Exception e) {
                        toast("Impossibile aprire la pagina Rai.");
                    }
                })
                .setNegativeButton("Indietro", (d, w) -> showProgramInfo())
                .setPositiveButton("Chiudi", null)
                .show();
    }

    private void refreshMoreMenuState() {
        if (moreMenuButton == null) return;
        String description = "Apri menu: ricerca, coda, timer, cronologia, aggiornamenti e info";
        if (searchPanel != null && searchPanel.getVisibility() == View.VISIBLE) {
            description += ". Ricerca aperta";
        }
        if (bound && service != null) {
            int queued = service.getUpNextIds().size();
            if (queued > 0) description += ". Coda: " + queued + " puntate";
            if (service.isSleepTimerActive()) {
                description += service.isSleepTimerUntilEpisodeEnd()
                        ? ". Timer fino a fine puntata" : ". Timer sonno attivo";
            }
        }
        moreMenuButton.setContentDescription(description);
    }

    private void showUpNextQueue() {
        if (!bound || service == null) {
            toast("Motore audio non ancora pronto.");
            return;
        }
        final List<String> ids = service.getUpNextIds();
        refreshMoreMenuState();
        if (ids.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Coda di riproduzione")
                    .setMessage("La coda è vuota. Tieni premuta una puntata "
                            + "nell'elenco per aggiungerla o impostarla come prossima.")
                    .setPositiveButton("Chiudi", null)
                    .show();
            return;
        }
        String[] entries = new String[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            Episode ep = findEpisodeById(ids.get(i));
            entries[i] = (i + 1) + ". " +
                    (ep == null ? "Puntata non disponibile" : ep.title);
        }
        new AlertDialog.Builder(this)
                .setTitle("Coda di riproduzione · " + ids.size())
                .setItems(entries, (d, index) -> showUpNextItemActions(ids.get(index)))
                .setNeutralButton("Svuota", (d, w) -> new AlertDialog.Builder(this)
                        .setTitle("Svuotare la coda?")
                        .setMessage("La puntata in ascolto non verrà interrotta.")
                        .setPositiveButton("Svuota", (d2, w2) -> {
                            service.clearUpNext();
                            refreshMoreMenuState();
                        })
                        .setNegativeButton("Annulla", null)
                        .show())
                .setNegativeButton("Chiudi", null)
                .show();
    }

    private void showUpNextItemActions(String id) {
        if (!bound || service == null) return;
        List<String> ids = service.getUpNextIds();
        int index = ids.indexOf(id);
        if (index < 0) {
            showUpNextQueue();
            return;
        }
        Episode ep = findEpisodeById(id);
        new AlertDialog.Builder(this)
                .setTitle(ep == null ? "Puntata non disponibile" : ep.title)
                .setItems(new String[]{"Sposta su", "Sposta giù",
                                "Rimuovi dalla coda", "Riproduci ora"},
                        (dialog, action) -> {
                            if (action == 0) service.moveUpNext(index, -1);
                            else if (action == 1) service.moveUpNext(index, 1);
                            else if (action == 2) service.removeFromUpNext(index);
                            else if (ep != null) {
                                service.removeFromUpNextById(id);
                                playEpisodeFromAutoMode(ep);
                            }
                            refreshMoreMenuState();
                            if (action < 3) showUpNextQueue();
                        })
                .setNegativeButton("Annulla", null)
                .show();
    }

    private void updateShuffleButton() {
        if (shuffleButton == null) return;

        shuffleButton.setContentDescription(
                shuffleEnabled
                        ? "Disattiva riproduzione casuale"
                        : "Attiva riproduzione casuale"
        );
        shuffleButton.setActivated(shuffleEnabled);
        shuffleButton.setBackgroundResource(shuffleEnabled
                ? R.drawable.shuffle_active_bg : R.drawable.button_bg);
        shuffleButton.setImageTintList(ColorStateList.valueOf(
                getResources().getColor(
                        shuffleEnabled ? R.color.headerText : R.color.textPrimary,
                        getTheme())));
    }

    private Episode randomEpisodeExcluding(Episode excluded) {
        if (visibleEpisodes.isEmpty()) return null;
        if (visibleEpisodes.size() == 1) return visibleEpisodes.get(0);
        // Only used while waiting for the service to bind. The service owns
        // the cycle once connected and records this first episode on select.
        int excludedIndex = indexOfVisible(excluded);
        int pick = random.nextInt(
                visibleEpisodes.size() - (excludedIndex >= 0 ? 1 : 0));
        if (excludedIndex >= 0 && pick >= excludedIndex) pick++;
        return visibleEpisodes.get(pick);
    }

    private void playRandomEpisode(boolean showToast) {
        if (!catalogLoaded) {
            toast("Catalogo non ancora disponibile.");
            return;
        }
        if (visibleEpisodes.isEmpty()) {
            toast("Nessuna puntata compatibile con i filtri selezionati.");
            return;
        }
        Episode randomEpisode = bound && service != null
                ? service.pickNextShuffleEpisode(selectedEpisode)
                : randomEpisodeExcluding(selectedEpisode);
        if (randomEpisode == null) return;

        playEpisodeFromAutoMode(randomEpisode);

        if (showToast) {
            toast("Shuffle · " + randomEpisode.title);
        }
    }

    private Episode sequentialEpisodeAfter(Episode current) {
        if (current == null || allEpisodes.isEmpty()) return null;

        for (int i = 0; i < allEpisodes.size(); i++) {
            if (allEpisodes.get(i).id.equals(current.id)) {
                int next = i + 1;
                return next < allEpisodes.size() ? allEpisodes.get(next) : null;
            }
        }

        return null;
    }

    private void playEpisodeFromAutoMode(Episode episode) {
        if (episode == null) return;

        selectedEpisode = episode;
        selectedVisibleIndex = indexOfVisible(episode);
        knownDurationMs = episode.durationMs;

        seekBar.setProgress(0);
        currentTime.setText("0:00");
        totalTime.setText(formatTime(knownDurationMs));
        updateSelectedUi(true);

        if (shuffleEnabled) {
            scrollToShuffleSelection();
        } else if (selectedVisibleIndex >= 0) {
            episodeList.setSelection(Math.max(0, selectedVisibleIndex - 2));
        }

        if (bound) {
            refreshPlaybackCatalog();
            service.selectEpisode(episode);
            service.togglePlayPause();
        } else {
            pendingAutoPlay = true;
            setStatus("Motore audio in avvio…", true);
        }
    }

    /**
     * La selezione puo' arrivare dal servizio mentre l'app non e' visibile.
     * Attendere il layout, poi posizionare la traccia nello spazio visibile.
     * Un vecchio callback non deve scorrere su una traccia ormai sostituita.
     */
    private void scrollToShuffleSelection() {
        if (!shuffleEnabled || !catalogLoaded || selectedEpisode == null
                || selectedEpisode.id == null || episodeList == null) return;
        final String expectedId = selectedEpisode.id;
        episodeList.post(() -> {
            if (destroyed || !activityStarted || !shuffleEnabled
                    || selectedEpisode == null
                    || !expectedId.equals(selectedEpisode.id)) return;
            int index = indexOfVisible(selectedEpisode);
            if (index < 0) return;
            selectedVisibleIndex = index;
            episodeList.setSelectionFromTop(index, Math.max(0, episodeList.getHeight() / 3));
        });
    }

    private int indexOfVisible(Episode ep) {
        if (ep == null) return -1;
        for (int i = 0; i < visibleEpisodes.size(); i++) if (visibleEpisodes.get(i).id.equals(ep.id)) return i;
        return -1;
    }

    private void changeEpisode(int delta, boolean autoPlay) {
        // Transport buttons follow the current audio, not the browsed tab.
        if (bound && service != null && selectedEpisode != null
                && !currentProgram.equals(selectedEpisode.program)) {
            if (delta < 0) service.previousEpisodeFromControls();
            else service.skipToNext();
            return;
        }
        if (visibleEpisodes.isEmpty()) return;
        int idx = indexOfVisible(selectedEpisode);
        if (idx < 0) idx = delta > 0 ? -1 : visibleEpisodes.size();
        idx += delta;
        if (idx < 0 || idx >= visibleEpisodes.size()) return;
        selectedVisibleIndex = idx;
        selectedEpisode = visibleEpisodes.get(idx);
        knownDurationMs = selectedEpisode.durationMs;
        seekBar.setProgress(0);
        currentTime.setText("0:00");
        totalTime.setText(formatTime(knownDurationMs));
        updateSelectedUi(true);
        episodeList.setSelection(Math.max(0, idx - 2));
        if (bound) {
            refreshPlaybackCatalog();
            service.selectEpisode(selectedEpisode);
            if (autoPlay) service.togglePlayPause();
        }
    }

    private void updateSelectedUi(boolean freshSelection) {
        if (selectedEpisode == null) return;
        if (adapter != null) adapter.setSelectedEpisodeId(selectedEpisode.id);
        selectedTitle.setText(selectedEpisode.title);
        if (miniTitle != null) miniTitle.setText(selectedEpisode.title);
        miniDurationMs = selectedEpisode.durationMs;
        String meta = selectedEpisode.dateDisplay
                + (selectedEpisode.durationMs > 0 ? "  ·  " + formatTime(selectedEpisode.durationMs) : "");
        if (isListened(selectedEpisode)) {
            meta += "  ·  ✓ Ascoltata";
        }
        selectedMeta.setText(RadioProgram.title(selectedEpisode.program) + " · " + meta);
        refreshDownloadButtonState();
        if (freshSelection) {
            knownDurationMs = selectedEpisode.durationMs;
            currentTime.setText("0:00");
            totalTime.setText(formatTime(knownDurationMs));
            seekBar.setProgress(0);
            updateMiniProgress(0L, knownDurationMs);
        } else if (miniSubtitle != null) {
            miniSubtitle.setText(selectedEpisode.dateDisplay + " · "
                    + formatTime(miniDurationMs));
        }
    }

    /**
     * Mostra la sottocartella pubblica in cui il DownloadManager salva
     * le puntate. Usa solo intent standard e nessun permesso globale ai file.
     */
    /** Reconcile UI badges against successful DownloadManager records, off the UI thread. */
    private void refreshOfflineLibraryState() {
        if (loadedCatalogs.isEmpty() || destroyed) return;
        final List<Episode> snapshot = knownEpisodes();
        io.execute(() -> {
            List<OfflineEpisodeLibrary.Item> completed =
                    OfflineEpisodeLibrary.scan(getApplicationContext(), snapshot);
            Set<String> ids = new HashSet<>();
            for (OfflineEpisodeLibrary.Item item : completed) {
                if (item.episode != null && item.episode.id != null) {
                    ids.add(item.episode.id);
                }
            }
            postUi(() -> {
                offlineEpisodeIds.clear();
                offlineEpisodeIds.addAll(ids);
                updateOfflineBadges();
                refreshDownloadButtonState();
            });
        });
    }

    private void updateOfflineBadges() {
        if (adapter != null) adapter.setOfflineState(
                offlineEpisodeIds, downloadingEpisodeId);
    }

    private void refreshDownloadButtonState() {
        if (downloadButton == null) return;
        String id = selectedEpisode == null || selectedEpisode.id == null
                ? "" : selectedEpisode.id;
        boolean ready = !id.isEmpty() && offlineEpisodeIds.contains(id);
        boolean active = activeDownloadId >= 0L || preparingDownload;
        boolean downloading = active && id.equals(downloadingEpisodeId);
        boolean failed = !active && !id.isEmpty() && id.equals(failedDownloadEpisodeId);
        int icon = ready ? R.drawable.ic_offline_ready_art
                : downloading ? R.drawable.ic_downloading_art
                : failed ? R.drawable.ic_download_error_art : R.drawable.ic_download_art;
        downloadButton.setImageResource(icon);
        downloadButton.setEnabled(!active);
        downloadButton.setContentDescription(ready ? "Scaricata: apri libreria offline"
                : downloading ? "Download in corso"
                : active ? "Attendi il download in corso"
                : failed ? "Download fallito: riprova" : "Scarica puntata selezionata");
    }

    private void openEpisodeDownloads() {
        if (loadedCatalogs.isEmpty()) {
            toast("Attendi il caricamento del catalogo.");
            return;
        }
        setStatus("Cerco le puntate scaricate…", true);
        final List<Episode> snapshot = knownEpisodes();
        io.execute(() -> {
            List<OfflineEpisodeLibrary.Item> downloaded =
                    OfflineEpisodeLibrary.scan(this, snapshot);
            postUi(() -> {
                offlineEpisodeIds.clear();
                for (OfflineEpisodeLibrary.Item item : downloaded) {
                    if (item.episode != null && item.episode.id != null) {
                        offlineEpisodeIds.add(item.episode.id);
                    }
                }
                updateOfflineBadges();
                refreshDownloadButtonState();
                setStatus("Libreria offline pronta", false);
                showOfflineLibrary(downloaded);
            });
        });
    }

    private void showOfflineLibrary(List<OfflineEpisodeLibrary.Item> downloaded) {
        if (destroyed || !activityStarted) return;
        if (downloaded.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Puntate scaricate")
                    .setMessage("Non risultano download completati nella cronologia "
                            + "di Broccoli's Ultimate Experience. Puoi anche aprire la cartella "
                            + "per vedere file copiati manualmente.")
                    .setPositiveButton("Apri cartella",
                            (d, w) -> openEpisodeDownloadsFolder())
                    .setNegativeButton("Chiudi", null)
                    .show();
            return;
        }
        String[] titles = new String[downloaded.size()];
        long bytes = 0L;
        for (int i = 0; i < downloaded.size(); i++) {
            OfflineEpisodeLibrary.Item item = downloaded.get(i);
            titles[i] = item.label();
            bytes += item.bytes;
        }
        new AlertDialog.Builder(this)
                .setTitle(String.format(Locale.ITALY,
                        "Puntate offline: %d · %.1f MB", downloaded.size(),
                        bytes / 1048576.0))
                .setItems(titles, (d, index) ->
                        showOfflineEpisodeActions(downloaded.get(index)))
                .setNeutralButton("Apri cartella",
                        (d, w) -> openEpisodeDownloadsFolder())
                .setNegativeButton("Chiudi", null)
                .show();
    }

    private void showOfflineEpisodeActions(OfflineEpisodeLibrary.Item item) {
        new AlertDialog.Builder(this)
                .setTitle(item.episode.title)
                .setItems(new String[]{"▶ Ascolta offline", "Elimina download", "Apri cartella"},
                        (d, index) -> {
                    if (index == 0) {
                        playOfflineEpisode(item);
                    } else if (index == 1) {
                        new AlertDialog.Builder(this)
                                .setTitle("Eliminare il download?")
                                .setMessage(item.episode.title
                                        + "\nLa puntata rimarrà nel catalogo online.")
                                .setPositiveButton("Elimina", (d2, w2) ->
                                        io.execute(() -> {
                                            boolean removed = OfflineEpisodeLibrary.delete(this, item);
                                            postUi(() -> {
                                                toast(removed ? "Download eliminato" :
                                                        "Impossibile eliminare il download");
                                                refreshOfflineLibraryState();
                                                openEpisodeDownloads();
                                            });
                                        }))
                                .setNegativeButton("Annulla", null)
                                .show();
                    } else {
                        openEpisodeDownloadsFolder();
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    private void playOfflineEpisode(OfflineEpisodeLibrary.Item item) {
        if (!bound || service == null) {
            toast("Motore audio non ancora pronto. Riprova.");
            return;
        }
        Uri uri = OfflineEpisodeLibrary.uriFor(this, item);
        if (uri == null) {
            toast("Download non disponibile. Aggiorna la libreria.");
            return;
        }
        selectedEpisode = item.episode;
        selectedVisibleIndex = indexOfVisible(item.episode);
        pendingRestoreEpisodeId = item.episode.id;
        knownDurationMs = item.episode.durationMs;
        updateSelectedUi(true);
        if (selectedVisibleIndex >= 0) {
            episodeList.setSelectionFromTop(selectedVisibleIndex, 0);
        }
        refreshPlaybackCatalog();
        service.selectDownloadedEpisode(item.episode, uri);
        service.togglePlayPause();
    }

    private void openEpisodeDownloadsFolder() {
        String folderId = "primary:" + Environment.DIRECTORY_DOWNLOADS
                + "/" + EPISODE_DOWNLOAD_FOLDER;
        Uri folderUri = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents", folderId);

        // Alcuni gestori file, incluso DocumentsUI su vari dispositivi,
        // aprono direttamente un documento di tipo directory.
        Intent directory = new Intent(Intent.ACTION_VIEW);
        directory.setDataAndType(
                folderUri, DocumentsContract.Document.MIME_TYPE_DIR);
        directory.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(directory);
            return;
        } catch (RuntimeException unsupported) {
            // Nessun gestore compatibile, oppure il provider nega l'apertura.
        }

        // Fallback ufficiale: selettore Android che parte dalla cartella
        // desiderata (EXTRA_INITIAL_URI puo' essere ignorato dal produttore).
        Intent browse = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        browse.addCategory(Intent.CATEGORY_OPENABLE);
        browse.setType("*/*");
        browse.putExtra(DocumentsContract.EXTRA_INITIAL_URI, folderUri);
        try {
            startActivity(browse);
            return;
        } catch (RuntimeException unsupported) {
            // Il dispositivo non espone neanche il selettore documenti.
        }

        // Ultima risorsa: l'interfaccia download del dispositivo.
        try {
            startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
        } catch (RuntimeException missing) {
            toast("Apri File > Download > " + EPISODE_DOWNLOAD_FOLDER);
        }
    }

    private void startDownload(Episode ep) {
        if (ep == null) {
            toast("Seleziona prima una puntata.");
            return;
        }
        if (ep.id != null && offlineEpisodeIds.contains(ep.id)) {
            openEpisodeDownloads();
            return;
        }
        if (activeDownloadId >= 0L || preparingDownload) {
            toast("È già in corso un download.");
            return;
        }
        failedDownloadEpisodeId = "";
        if (Build.VERSION.SDK_INT <= 28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = ep;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }
        preparingDownload = true;
        downloadingEpisodeId = ep.id == null ? "" : ep.id;
        updateOfflineBadges();
        refreshDownloadButtonState();
        setStatus("Preparo il download…", true);
        io.execute(() -> {
            try {
                String url = RaiClient.resolveAudioUrl(ep);
                String ext = RaiClient.extensionFor(url, "");
                String date = ep.dateIso == null ? "" : ep.dateIso;
                String filename = RaiClient.safeName(RadioProgram.downloadPrefix(ep.program)
                        + (date.isEmpty() ? "" : date + " - ") + ep.title) + ext;
                DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                req.setTitle(ep.title);
                req.setDescription(RadioProgram.title(ep.program) + " · Puntata");
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                req.setAllowedOverMetered(true);
                req.setAllowedOverRoaming(false);
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                        EPISODE_DOWNLOAD_FOLDER + "/" + filename);
                DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                long downloadId = dm.enqueue(req);
                postUi(() -> beginDownloadProgress(dm, downloadId, ep.id));
            } catch (Exception e) {
                postUi(() -> {
                    preparingDownload = false;
                    downloadingEpisodeId = "";
                    failedDownloadEpisodeId = ep.id == null ? "" : ep.id;
                    updateOfflineBadges();
                    refreshDownloadButtonState();
                    setStatus("Download non riuscito: " + message(e), false);
                });
            }
        });
    }

    private void beginDownloadProgress(DownloadManager dm, long downloadId,
                                      String episodeId) {
        activeDownloadManager = dm;
        activeDownloadId = downloadId;
        preparingDownload = false;
        downloadingEpisodeId = episodeId == null ? "" : episodeId;

        prefs.edit()
                .putLong("active_download_id", downloadId)
                .putString("active_download_episode_id", downloadingEpisodeId)
                .apply();

        updateOfflineBadges();
        refreshDownloadButtonState();
        downloadProgress.setMax(100);
        downloadProgress.setProgress(0);
        downloadProgress.setIndeterminate(true);
        downloadProgress.setVisibility(View.VISIBLE);
        downloadProgressText.setText("Download in preparazione…");
        downloadProgressText.setVisibility(View.VISIBLE);
        setStatus("Download avviato · cartella Download/" + EPISODE_DOWNLOAD_FOLDER, false);
        downloadHandler.removeCallbacks(downloadProgressPoller);
        downloadHandler.post(downloadProgressPoller);
    }

    private void updateDownloadProgress() {
        if (activeDownloadManager == null || activeDownloadId < 0) return;

        DownloadManager.Query query = new DownloadManager.Query().setFilterById(activeDownloadId);
        try (Cursor cursor = activeDownloadManager.query(query)) {
            if (cursor == null || !cursor.moveToFirst()) {
                finishDownloadProgress(false, "Download non disponibile");
                return;
            }

            int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            long downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));

            if (total > 0) {
                int percent = (int) Math.max(0, Math.min(100, Math.round(downloaded * 100.0 / total)));
                downloadProgress.setIndeterminate(false);
                downloadProgress.setProgress(percent);
                downloadProgressText.setText(String.format(Locale.ITALY,
                        "Download %d%% · %.1f / %.1f MB", percent, downloaded / 1048576.0, total / 1048576.0));
            } else {
                downloadProgress.setIndeterminate(true);
                downloadProgressText.setText(String.format(Locale.ITALY,
                        "Download… %.1f MB", downloaded / 1048576.0));
            }

            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                downloadProgress.setIndeterminate(false);
                downloadProgress.setProgress(100);
                downloadProgressText.setText("Download 100% · completato");
                finishDownloadProgress(true, "Download completato · cartella Download/Successo - Storie e voci dal Novecento");
                return;
            }
            if (status == DownloadManager.STATUS_FAILED) {
                finishDownloadProgress(false, "Download non riuscito");
                return;
            }

            downloadHandler.postDelayed(downloadProgressPoller, 500);
        } catch (Exception e) {
            finishDownloadProgress(false, "Errore monitoraggio download: " + message(e));
        }
    }

    private void finishDownloadProgress(boolean success, String status) {
        downloadHandler.removeCallbacks(downloadProgressPoller);
        activeDownloadId = -1L;
        activeDownloadManager = null;
        if (!success) failedDownloadEpisodeId = downloadingEpisodeId;
        else failedDownloadEpisodeId = "";
        downloadingEpisodeId = "";

        prefs.edit()
                .remove("active_download_id")
                .remove("active_download_episode_id")
                .apply();

        updateOfflineBadges();
        refreshDownloadButtonState();
        if (success) refreshOfflineLibraryState();
        setStatus(status, false);

        if (success) {
            downloadHandler.postDelayed(() -> {
                if (activeDownloadId < 0) {
                    downloadProgress.setVisibility(View.GONE);
                    downloadProgressText.setVisibility(View.GONE);
                }
            }, 1800);
        } else {
            downloadProgress.setVisibility(View.GONE);
            downloadProgressText.setVisibility(View.GONE);
        }
    }

    private void updateLiveRadioHint() {
        if (liveAutoSwitch == null || prefs == null) return;
        LiveProgramStatus.Snapshot schedule =
                LiveProgramStatus.at(java.time.ZonedDateTime.now(LiveProgramStatus.ROME));
        boolean enabled = LiveRadioScheduler.enabled(this);
        String connectionText = LiveRadioConnection.label(
                enabled, schedule.inWindow, LiveRadioScheduler.canSchedulePrecisely(this),
                prefs.getString(LiveRadioConnection.KEY_STATE, LiveRadioConnection.STOPPED),
                prefs.getLong(LiveRadioConnection.KEY_UPDATED_AT, 0L),
                System.currentTimeMillis());

        // All status information lives INSIDE the existing 48dp ToggleButton.
        // Changing its text never toggles checked state or restarts audio.
        String compactText = LiveButtonText.compose(enabled, schedule, connectionText);
        liveAutoSwitch.setTextOn(compactText);
        liveAutoSwitch.setTextOff(compactText);
        liveAutoSwitch.setText(compactText);

        // Keep the full schedule and connection detail accessible to TalkBack.
        liveAutoSwitch.setContentDescription(
                (enabled ? "Disattiva" : "Attiva") + " la diretta del programma. "
                + "Lunedì–venerdì 05:35–06:00, ora italiana. "
                + LiveProgramStatus.summary(schedule) + ". " + connectionText);
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED && pendingDownload != null) {
            Episode ep = pendingDownload;
            pendingDownload = null;
            startDownload(ep);
        }
    }

    boolean canShowUpdatePrompt() {
        return activityStarted && !destroyed && !isFinishing();
    }

    boolean showPendingApkUpdate() {
        return apkUpdateDownloader.showPendingOnDemand();
    }

    void beginApkUpdateDownload(String url, String sha, long expectedSize, long versionCode) {
        apkUpdateDownloader.start(url, sha, expectedSize, versionCode);
    }

    void showUpdateDownloadStatus(String status) {
        if (updateDownloadHint == null || destroyed) return;
        updateDownloadHint.setText(status);
        updateDownloadHint.setVisibility(android.view.View.VISIBLE);
    }

    private void setStatus(String text, boolean busy) {
        if (statusText != null) {
            statusText.setText(text);
        }

        if (loadingProgress != null) {
            loadingProgress.setVisibility(
                    busy ? View.VISIBLE : View.GONE
            );
        }
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
    private static String message(Exception e) {
        String m = e.getMessage();
        return m == null || m.trim().isEmpty() ? e.getClass().getSimpleName() : m;
    }

    public static String formatTime(long ms) {
        long total = Math.max(0, ms) / 1000;
        long h = total / 3600;
        long m = (total % 3600) / 60;
        long s = total % 60;
        if (h > 0) return String.format(Locale.ITALY, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.ITALY, "%d:%02d", m, s);
    }

    @Override public void onStatus(String text, boolean busy) {
        postUi(() -> {
            setStatus(text, busy);
            refreshMoreMenuState();
        });
    }

    @Override public void onPlaybackState(boolean playing, boolean prepared) {
        postUi(() -> {
            boolean changed = miniPlaying != playing;
            miniPlaying = playing;
            playButton.setImageResource(playing
                    ? R.drawable.ic_pause_art : R.drawable.ic_play_art);
            miniPlayButton.setImageResource(playing
                    ? R.drawable.ic_pause_art : R.drawable.ic_play_art);
            playButton.setContentDescription(playing ? "Metti in pausa" : "Riproduci");
            miniPlayButton.setContentDescription(playing ? "Metti in pausa" : "Riproduci");
            if (changed) {
                miniPlayButton.animate().cancel();
                miniPlayButton.setScaleX(0.9f);
                miniPlayButton.setScaleY(0.9f);
                miniPlayButton.animate().scaleX(1f).scaleY(1f).setDuration(170L).start();
            }
            updateMiniProgress(miniPositionMs, knownDurationMs);
        });
    }

    @Override public void onPosition(long positionMs, long durationMs) {
        postUi(() -> {
            if (durationMs > 0) knownDurationMs = durationMs;
            if (!userSeeking) {
                int p = knownDurationMs > 0 ? (int) Math.round((positionMs / (double) knownDurationMs) * seekBar.getMax()) : 0;
                seekBar.setProgress(Math.max(0, Math.min(seekBar.getMax(), p)));
                currentTime.setText(formatTime(positionMs));
            }
            totalTime.setText(formatTime(knownDurationMs));
            updateMiniProgress(positionMs, knownDurationMs);
        });
    }

    @Override public void onEpisode(Episode episode) {
        postUi(() -> {
            if (episode == null) return;
            selectedEpisode = episode;
            pendingRestoreEpisodeId = episode.id == null ? "" : episode.id;
            selectedVisibleIndex = indexOfVisible(episode);
            updateSelectedUi(false);
            refreshMoreMenuState();
            // On a user tap keep the exact current scroll position. Only
            // automatic Shuffle selections should reveal the played episode.
            boolean originatedFromTap = episode.id != null
                    && episode.id.equals(recentTapEpisodeId)
                    && android.os.SystemClock.elapsedRealtime() <= recentTapExpiresAtMs;
            recentTapEpisodeId = "";
            recentTapExpiresAtMs = 0L;
            if (shuffleEnabled && !originatedFromTap) {
                scrollToShuffleSelection();
            }
        });
    }


    @Override public void onListenedChanged(Episode episode) {
        postUi(() -> {
            if (episode == null || episode.id == null) return;

            listenedIds.add(episode.id);
            adapter.notifyDataSetChanged();

            if (selectedEpisode != null && selectedEpisode.id.equals(episode.id)) {
                updateSelectedUi(false);
            }

            // Aggiorna anche i contatori senza cambiare il filtro corrente.
            applyFilter();
        });
    }


    @Override
    public void onPlaybackCompleted(Episode episode) {
        postUi(() -> {
            if (episode == null) return;

            listenedIds.add(episode.id);
            adapter.notifyDataSetChanged();

            // La scelta della puntata seguente ora vive nel Service.
            // In questo modo Shuffle/continua funzionano anche mentre
            // MainActivity è in background o viene ricreata da Android.
        });
    }

    @Override public void onError(String message) { postUi(() -> toast(message)); }


    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);

        if (activityStarted) {
            synchronizePlaybackService();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        LiveRadioScheduler.schedule(this);
        // Rispetta eventuale arresto dalla notifica senza una nuova attivazione.
        if (liveAutoSwitch != null) {
            syncingLiveSwitch = true;
            liveAutoSwitch.setChecked(LiveRadioScheduler.enabled(this));
            syncingLiveSwitch = false;
        }
        updateLiveRadioHint();

        themeHandler.removeCallbacks(themeCheckRunnable);
        themeHandler.post(themeCheckRunnable);
    }

    @Override
    protected void onPause() {
        themeHandler.removeCallbacks(themeCheckRunnable);
        super.onPause();
    }

    @Override
    protected void onStop() {
        activityStarted = false;
        liveStatusHandler.removeCallbacks(liveStatusTick);
        sleepTimerUiHandler.removeCallbacks(sleepTimerUiTick);
        apkUpdateDownloader.onStop();

        persistUiState();

        downloadHandler.removeCallbacks(downloadProgressPoller);
        unbindPlaybackService();

        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putString(
                "selected_episode_id",
                selectedEpisode != null ? selectedEpisode.id : ""
        );

        outState.putInt(
                "list_position",
                episodeList != null
                        ? Math.max(0, episodeList.getFirstVisiblePosition())
                        : 0
        );
    }

    @Override
    public void onTrimMemory(int level) {
        persistUiState();
        super.onTrimMemory(level);
    }

    @Override
    public void onLowMemory() {
        persistUiState();
        super.onLowMemory();
    }

    /**
     * Una chiusura esplicita (tasto o gesto Indietro) ferma entrambi i
     * servizi. Il tasto Home e lo spegnimento dello schermo NON sono chiusure.
     */
    private void closeAppCompletely() {
        if (exitingApp) return;
        exitingApp = true;
        if (bound && service != null) {
            service.shutdownForAppExit();
        }
        PlaybackExit.stopAll(this);
        finishAndRemoveTask();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Close the secondary search view first, without stopping audio.
        if (searchPanel != null && searchPanel.getVisibility() == View.VISIBLE) {
            toggleSearchPanel();
            return;
        }
        closeAppCompletely();
    }

    @Override
    protected void onDestroy() {
        // onDestroy viene chiamato anche durante i cambi di configurazione.
        // Ferma il player solo se l'Activity sta davvero terminando.
        if (isFinishing()) {
            if (bound && service != null) {
                service.shutdownForAppExit();
            }
            PlaybackExit.stopAll(this);
        }
        destroyed = true;

        themeHandler.removeCallbacksAndMessages(null);
        liveStatusHandler.removeCallbacksAndMessages(null);
        downloadHandler.removeCallbacksAndMessages(null);
        searchHandler.removeCallbacksAndMessages(null);
        sleepTimerUiHandler.removeCallbacksAndMessages(null);

        unbindPlaybackService();

        catalogIo.shutdownNow();
        io.shutdownNow();

        super.onDestroy();
    }
}

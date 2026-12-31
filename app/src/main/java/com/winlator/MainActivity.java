package com.winlator;

import android.Manifest;
import android.app.Activity;
import java.util.ArrayList;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;

import com.google.android.material.navigation.NavigationView;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.LocaleHelper;
import com.winlator.core.PreloaderDialog;
import com.winlator.container.ContainerManager;
import com.winlator.deck.FrozenGame;
import com.winlator.deck.GameStore;
import com.winlator.deck.PlayDialog;
import com.winlator.deck.AboutFragment;
import com.winlator.deck.AppearanceFragment;
import com.winlator.deck.LibraryFragment;
import com.winlator.deck.RuntimesFragment;
import com.winlator.deck.SavesFragment;
import com.winlator.deck.Updater;
import com.winlator.deck.WavesView;
import com.winlator.xenvironment.RootFSInstaller;

public class MainActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {
    public static final boolean DEBUG_MODE = false; // FIXME change to false
    public static final @IntRange(from = 1, to = 19) byte CONTAINER_PATTERN_COMPRESSION_LEVEL = 9;
    public static final byte PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE = 1;
    public static final byte OPEN_FILE_REQUEST_CODE = 2;
    public static final byte EDIT_INPUT_CONTROLS_REQUEST_CODE = 3;
    public static final byte OPEN_DIRECTORY_REQUEST_CODE = 4;
    private DrawerLayout drawerLayout;
    public final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
    private boolean editInputControls = false;
    private int selectedProfileId;
    private Callback<Uri> openFileCallback;
    private Callback<ArrayList<Uri>> openFilesCallback;
    private SharedPreferences preferences;
    private Fragment currentFragment;
    private WavesView wavesView;
    private boolean darkTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main_activity);

        drawerLayout = findViewById(R.id.DrawerLayout);
        NavigationView navigationView = findViewById(R.id.NavigationView);
        navigationView.setNavigationItemSelectedListener(this);

        setSupportActionBar(findViewById(R.id.Toolbar));
        ActionBar actionBar = getSupportActionBar();
        actionBar.setDisplayHomeAsUpEnabled(true);

        preferences = PreferenceManager.getDefaultSharedPreferences(this);
        wavesView = findViewById(R.id.WavesView);
        darkTheme = preferences.getInt("app_theme", SettingsFragment.APP_THEME_DARK) == SettingsFragment.APP_THEME_DARK;
        if (darkTheme) {
            findViewById(R.id.Toolbar).setBackgroundColor(0);
            navigationView.setBackgroundResource(R.drawable.deck_drawer);
        }

        Intent intent = getIntent();
        editInputControls = intent.getBooleanExtra("edit_input_controls", false);
        if (editInputControls) {
            selectedProfileId = intent.getIntExtra("selected_profile_id", 0);
            actionBar.setHomeAsUpIndicator(R.drawable.icon_action_bar_back);
            onNavigationItemSelected(navigationView.getMenu().findItem(R.id.menu_item_input_controls));
            navigationView.setCheckedItem(R.id.menu_item_input_controls);
        }
        else {
            int selectedMenuItemId = intent.getIntExtra("selected_menu_item_id", 0);
            int menuItemId = selectedMenuItemId > 0 ? selectedMenuItemId : R.id.menu_item_library;

            actionBar.setHomeAsUpIndicator(R.drawable.deck_menu);
            onNavigationItemSelected(navigationView.getMenu().findItem(menuItemId));
            navigationView.setCheckedItem(menuItemId);
            if (!requestAppPermissions()) RootFSInstaller.installIfNeeded(this);

            if (savedInstanceState == null) Updater.checkOnStart(this);
            // Chosen while another game had to be closed first.
            Intent next = savedInstanceState == null ? FrozenGame.takeNext(this) : null;
            if (next != null) PlayDialog.start(this, next);

            int containerId = intent.getIntExtra("container_id", 0);
            String startPath = intent.getStringExtra("start_path");
            if (containerId > 0 && startPath != null) {
                showFragment(new ContainerFileManagerFragment(containerId, startPath));
            }
        }
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(newBase));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                RootFSInstaller.installIfNeeded(this);
            }
            else finish();
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MainActivity.OPEN_FILE_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            Callback<Uri> callback = openFileCallback;
            Callback<ArrayList<Uri>> listCallback = openFilesCallback;
            openFileCallback = null;
            openFilesCallback = null;
            if (data == null) return;
            if (listCallback != null) {
                ArrayList<Uri> uris = new ArrayList<>();
                ClipData clip = data.getClipData();
                if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
                else if (data.getData() != null) uris.add(data.getData());
                listCallback.call(uris);
            }
            else if (callback != null) callback.call(data.getData());
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if ((newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) && currentFragment instanceof BaseFileManagerFragment) {
            ((BaseFileManagerFragment)currentFragment).onOrientationChanged();
        }
    }

    @Override
    public void onBackPressed() {
        if (currentFragment != null && currentFragment.isVisible()) {
            if (currentFragment instanceof BaseFileManagerFragment) {
                BaseFileManagerFragment fileManagerFragment = (BaseFileManagerFragment)currentFragment;
                if (fileManagerFragment.onBackPressed()) return;
            }
            else if (currentFragment instanceof LibraryFragment) {
                // Closing this screen would bring the frozen game up instead.
                if (FrozenGame.any()) moveTaskToBack(true);
                else finish();
                return;
            }
        }

        openLibrary();
    }

    public void openLibrary() {
        ((NavigationView)findViewById(R.id.NavigationView)).setCheckedItem(R.id.menu_item_library);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) actionBar.setHomeAsUpIndicator(R.drawable.deck_menu);
        showFragment(new LibraryFragment());
    }

    private void openDesktop() {
        if (!isSystemReady()) {
            AppUtils.showToast(this, R.string.deck_system_not_ready);
            return;
        }
        preloaderDialog.show(R.string.deck_preparing);
        GameStore.withContainer(this, new ContainerManager(this), (container) -> {
            preloaderDialog.close();
            if (container == null) return;
            Intent intent = new Intent(this, XServerDisplayActivity.class);
            intent.putExtra("container_id", container.id);
            FrozenGame.launch(this, intent);
        });
    }

    public WavesView getWaves() {
        return wavesView;
    }

    public boolean isSystemReady() {
        return RootFSInstaller.isUpToDate(this);
    }

    public void setOpenFileCallback(Callback<Uri> openFileCallback) {
        this.openFileCallback = openFileCallback;
        openFilesCallback = null;
    }

    /** Lets the user pick files of a kind; several where the callback takes a list. */
    public void pickFiles(String type, Callback<ArrayList<Uri>> callback) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(type);
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        openFileCallback = null;
        openFilesCallback = callback;
        startActivityForResult(intent, OPEN_FILE_REQUEST_CODE);
    }

    private boolean requestAppPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return false;

        String[] permissions = new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE};
        ActivityCompat.requestPermissions(this, permissions, PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem menuItem) {
        int itemId = menuItem.getItemId();
        if (itemId == R.id.menu_item_add ||
            itemId == R.id.menu_item_home ||
            itemId == R.id.menu_item_view_style ||
            itemId == R.id.menu_item_new_folder) {
            return super.onOptionsItemSelected(menuItem);
        }
        else {
            if (editInputControls) {
                setResult(RESULT_OK);
                finish();
            }
            else {
                if (currentFragment instanceof BaseFileManagerFragment) {
                    BaseFileManagerFragment fileManagerFragment = (BaseFileManagerFragment)currentFragment;
                    if (fileManagerFragment.onOptionsMenuClicked()) return true;
                }
                drawerLayout.openDrawer(GravityCompat.START);
            }
            return true;
        }
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.getBackStackEntryCount() > 0) {
            fragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }

        // These change files that a frozen game still has open.
        int id = item.getItemId();
        if ((id == R.id.menu_item_desktop || id == R.id.menu_item_runtimes || id == R.id.menu_item_containers || id == R.id.menu_item_appearance || id == R.id.menu_item_settings) && FrozenGame.blocks(this)) {
            drawerLayout.closeDrawer(GravityCompat.START);
            return false;
        }

        switch (item.getItemId()) {
            case R.id.menu_item_library:
                showFragment(new LibraryFragment());
                break;
            case R.id.menu_item_runtimes:
                showFragment(new RuntimesFragment());
                break;
            case R.id.menu_item_desktop:
                openDesktop();
                break;
            case R.id.menu_item_containers:
                showFragment(new ContainersFragment());
                break;
            case R.id.menu_item_input_controls:
                showFragment(new InputControlsFragment(selectedProfileId));
                break;
            case R.id.menu_item_appearance:
                showFragment(new AppearanceFragment());
                break;
            case R.id.menu_item_saves:
                showFragment(new SavesFragment());
                break;
            case R.id.menu_item_settings:
                showFragment(new SettingsFragment());
                break;
            case R.id.menu_item_update:
                Updater.check(this, true);
                break;
            case R.id.menu_item_about:
                showFragment(new AboutFragment());
                break;
        }
        return true;
    }

    public void showFragment(Fragment fragment) {
        // The pages taken over from Winlator have dark text in the light theme.
        boolean own = fragment.getClass().getName().startsWith("com.winlator.deck.");
        wavesView.setVisibility(own || darkTheme ? View.VISIBLE : View.INVISIBLE);
        wavesView.setDim(!(fragment instanceof LibraryFragment));
        // The library puts its logo there itself.
        if (!(fragment instanceof LibraryFragment) && getSupportActionBar() != null) getSupportActionBar().setLogo(null);

        FragmentManager fragmentManager = getSupportFragmentManager();
        fragmentManager.beginTransaction()
            .replace(R.id.FLFragmentContainer, fragment)
            .commit();

        drawerLayout.closeDrawer(GravityCompat.START);
        currentFragment = fragment;
    }
}
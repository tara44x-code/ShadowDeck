package com.winlator.deck;

import androidx.preference.PreferenceManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Point;
import android.view.Display;
import android.view.WindowManager;

import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.DXWrappers;
import com.winlator.container.Drive;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.FileUtils;
import com.winlator.core.KeyValueSet;
import com.winlator.core.StringUtils;
import com.winlator.win32.PEParser;
import com.winlator.widget.FrameRating;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;

/** Games are ordinary Winlator shortcuts, so every setting works in the original dialogs too. */
public abstract class GameStore {
    public static final String VIRTUAL_GAMEPAD_PROFILE = "3";
    public static final String STORAGE_ROOT = "/storage/emulated/0";

    public enum Mode {
        BATTERY(540, 30), SMOOTH(540, 60), BALANCED(720, 40), MAX(900, 60);

        public final int height;
        public final int fps;

        Mode(int height, int fps) {
            this.height = height;
            this.fps = fps;
        }
    }

    public static ArrayList<Shortcut> loadGames(ContainerManager manager) {
        ArrayList<Shortcut> games = new ArrayList<>();
        for (Shortcut shortcut : manager.loadShortcuts(null)) {
            if (shortcut.file.isFile() && shortcut.path != null && !shortcut.path.isEmpty()) games.add(shortcut);
        }
        return games;
    }

    /** Every game shares one Windows environment unless the user creates more. */
    public static void withContainer(Context context, ContainerManager manager, Callback<Container> callback) {
        if (!manager.getContainers().isEmpty()) {
            callback.call(manager.getContainers().get(0));
            return;
        }

        try {
            JSONObject data = new JSONObject();
            data.put("name", "ShadowDeck");
            data.put("screenSize", Container.DEFAULT_SCREEN_SIZE);
            data.put("graphicsDriver", GraphicsDrivers.getDefaultDriver(context));
            data.put("drives", Container.DEFAULT_DRIVES+"F:"+STORAGE_ROOT);
            data.put("wincomponents", "direct3d=1,directsound=1,directmusic=1,directshow=0,directplay=0,xaudio=1,vcrun2005=1,vcrun2010=1,wmdecoder=1");
            data.put("hudMode", FrameRating.Mode.DISABLED.ordinal());
            manager.createContainerAsync(data, callback);
        }
        catch (JSONException e) {
            callback.call(null);
        }
    }

    /** Maps an Android path to a Windows path, adding a drive letter (SD card, USB) when none covers it. */
    public static String toDOSPath(Container container, File file) {
        String path = file.getAbsolutePath();
        String drive = container.getRootDir().getAbsolutePath()+"/.wine/drive_c/";
        if (path.startsWith(drive)) return "C:\\"+path.substring(drive.length()).replace("/", "\\");
        for (Drive drive : container.drivesIterator()) {
            String root = StringUtils.removeEndSlash(drive.path);
            if (path.startsWith(root+"/")) return drive.letter+":"+path.substring(root.length()).replace("/", "\\");
        }

        String root = path.startsWith(STORAGE_ROOT+"/") ? STORAGE_ROOT : volumeRoot(path);
        String letter = null;
        for (char candidate = 'F'; candidate <= 'W' && letter == null; candidate++) {
            boolean used = false;
            for (Drive drive : container.drivesIterator()) if (drive.letter.charAt(0) == candidate) used = true;
            if (!used) letter = String.valueOf(candidate);
        }
        if (root == null || letter == null) return null;

        container.setDrives(container.getDrives()+letter+":"+root);
        container.saveData();
        return letter+":"+path.substring(root.length()).replace("/", "\\");
    }

    /** /storage/XXXX-XXXX/... to /storage/XXXX-XXXX */
    static String volumeRoot(String path) {
        String[] parts = path.split("/");
        return parts.length > 3 && parts[1].equals("storage") ? "/storage/"+parts[2] : null;
    }

    public static File addGame(Context context, Container container, File exeFile, String name) {
        String dosPath = toDOSPath(container, exeFile);
        if (dosPath == null) return null;

        File desktopDir = new File(container.getUserDir(), "Desktop");
        if (!desktopDir.isDirectory() && !desktopDir.mkdirs()) return null;

        name = cleanName(name);
        File file = new File(desktopDir, name+".desktop");
        for (int i = 2; file.exists(); i++) file = new File(desktopDir, name+" ("+i+").desktop");

        String content = "[Desktop Entry]\nType=Application\nName="+name+"\nExec=wine "+exeFile.getName()+"\n"+
            "StartupWMClass="+exeFile.getName().toLowerCase(Locale.ENGLISH)+"\n\n[Extra Data]\n"+
            "exePath="+dosPath+"\ndeckId="+UUID.randomUUID()+"\n";
        if (!FileUtils.writeString(file, content)) return null;

        Shortcut shortcut = new Shortcut(container, file);
        applyMode(context, shortcut, Mode.BALANCED);
        shortcut.putExtra("controlsProfile", VIRTUAL_GAMEPAD_PROFILE);
        shortcut.putExtra("forceFullscreen", "1");
        shortcut.putExtra("hudMode", String.valueOf(FrameRating.Mode.SIMPLE.ordinal()));
        shortcut.saveData();

        try {
            Bitmap icon = PEParser.extractIcon(exeFile);
            if (icon != null) saveBitmap(icon, iconFile(context, shortcut), Bitmap.CompressFormat.PNG);
        }
        catch (Exception e) {
            // A packed or damaged resource table only costs us the fallback icon.
        }
        return file;
    }

    public static String cleanName(String name) {
        name = StringUtils.clearReservedChars(name).replaceAll("[\\r\\n=\\[\\]]", " ").replaceAll("\\s+", " ").trim();
        return name.isEmpty() ? "Game" : name;
    }

    /** Best guess for a readable title: exe metadata when it is meaningful, otherwise the folder name. */
    public static String guessName(File exeFile) {
        try {
            PEParser.FileVersionInfo info = PEParser.getFileVersionInfo(exeFile);
            if (info != null && info.ProductName != null) {
                String product = info.ProductName.replaceAll("[™®©]", "").trim();
                if (product.length() > 2 && !product.toLowerCase(Locale.ENGLISH).matches(".*(unreal|bootstrap|launcher|setup|application|unity).*")) return cleanName(product);
            }
        }
        catch (Exception e) {}

        File folder = exeFile.getParentFile();
        while (folder != null && folder.getName().toLowerCase(Locale.ENGLISH).matches("(bin|binaries|win32|win64|x64|x86|bin32|bin64|system|release|retail)")) folder = folder.getParentFile();
        boolean genericFolder = folder == null || folder.getName().matches("(0|[0-9A-F]{4}-[0-9A-F]{4}|Download|Games|games)");
        return cleanName((genericFolder ? FileUtils.getBasename(exeFile.getName()) : folder.getName()).replace("_", " "));
    }

    // --- covers -----------------------------------------------------------------------------

    private static File assetFile(Context context, Shortcut shortcut, String suffix) {
        String id = shortcut.getExtra("deckId");
        if (id.isEmpty()) {
            id = UUID.randomUUID().toString();
            shortcut.putExtra("deckId", id);
            shortcut.saveData();
        }
        File dir = new File(context.getFilesDir(), "covers");
        if (!dir.isDirectory()) dir.mkdirs();
        return new File(dir, id+suffix);
    }

    /** Lives in private storage: it stays until the user removes it or removes the game. */
    public static File coverFile(Context context, Shortcut shortcut) {
        return assetFile(context, shortcut, ".jpg");
    }

    public static File iconFile(Context context, Shortcut shortcut) {
        return assetFile(context, shortcut, ".png");
    }

    public static boolean saveBitmap(Bitmap bitmap, File file, Bitmap.CompressFormat format) {
        File temp = new File(file.getPath()+".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            if (!bitmap.compress(format, 92, out)) return false;
        }
        catch (IOException e) {
            temp.delete();
            return false;
        }
        return temp.renameTo(file);
    }

    public static Bitmap decode(File file, int targetWidth) {
        if (!file.isFile()) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        options.inSampleSize = 1;
        while (options.outWidth / (options.inSampleSize * 2) >= targetWidth) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(file.getPath(), options);
    }

    public static void removeGame(Context context, Shortcut shortcut) {
        coverFile(context, shortcut).delete();
        iconFile(context, shortcut).delete();
        shortcut.remove();
    }

    public static boolean renameGame(Shortcut shortcut, String name) {
        File parent = shortcut.file.getParentFile();
        File target = new File(parent, cleanName(name)+".desktop");
        if (target.exists()) return false;

        File link = new File(parent, shortcut.name+".lnk");
        if (!shortcut.file.renameTo(target)) return false;
        if (link.isFile()) link.renameTo(new File(parent, cleanName(name)+".lnk"));
        File saves = savesFolder(shortcut.name);
        if (saves.isDirectory()) saves.renameTo(savesFolder(name));
        return true;
    }

    // --- performance settings ----------------------------------------------------------------

    /** Resolution with the panel's own shape, so the picture fills the screen without stretching. */
    public static String screenSize(Context context, int height) {
        Point size = new Point();
        Display display = ((WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
        display.getRealSize(size);
        return screenSize(Math.max(size.x, size.y), Math.min(size.x, size.y), height);
    }

    static String screenSize(int longSide, int shortSide, int height) {
        int width = Math.round((float)height * longSide / shortSide / 8) * 8;
        return width+"x"+height;
    }

    /** DXVK (or WineD3D) settings first, VKD3D second. */
    private static KeyValueSet[] dxConfigs(Shortcut shortcut) {
        String dxwrapper = shortcut.getExtra("dxwrapper", shortcut.container.getDXWrapper());
        return DXWrappers.parseConfigs(dxwrapper, shortcut.getExtra("dxwrapperConfig", shortcut.container.getDXWrapperConfig()));
    }

    public static int getFpsLimit(Shortcut shortcut) {
        try {
            return Integer.parseInt(dxConfigs(shortcut)[0].get("framerate", "0"));
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    public static void setFpsLimit(Shortcut shortcut, int fps) {
        KeyValueSet[] configs = dxConfigs(shortcut);
        configs[0].put("framerate", String.valueOf(fps));
        shortcut.putExtra("dxwrapperConfig", configs[0]+"|"+configs[1]);
    }

    public static void applyMode(Context context, Shortcut shortcut, Mode mode) {
        shortcut.putExtra("screenSize", screenSize(context, mode.height));
        shortcut.putExtra("sharpen", mode.height < 720 ? "1" : null);
        setFpsLimit(shortcut, mode.fps);
    }

    /** Index of the matching mode, or -1 when the user fine-tuned the values. */
    public static int currentMode(Context context, Shortcut shortcut) {
        String size = shortcut.getExtra("screenSize", shortcut.container.getScreenSize());
        int fps = getFpsLimit(shortcut);
        for (Mode mode : Mode.values()) {
            if (fps == mode.fps && size.equals(screenSize(context, mode.height))) return mode.ordinal();
        }
        return -1;
    }

    public static void resetSettings(Context context, Shortcut shortcut) {
        for (String key : new String[]{"execArgs", "graphicsDriver", "graphicsDriverConfig", "dxwrapper", "dxwrapperConfig", "audioDriver",
                "audioDriverConfig", "wincomponents", "envVars", "box64Preset", "box64Auto", "videos", "crashNote", "askStart", "freeze", "dinputMapperType", "stretch", "recordLog", "keepTouchControls",
                "gyroMode", "gyroTarget", "gyroAimButton", "gyroSensX", "gyroSensY", "gyroSmooth", "gyroDeadZone", "gyroInvertX", "gyroInvertY", "trainerAuto", "directx", "tombRaiderDx"}) shortcut.putExtra(key, null);
        applyMode(context, shortcut, Mode.BALANCED);
        shortcut.putExtra("controlsProfile", VIRTUAL_GAMEPAD_PROFILE);
        shortcut.putExtra("forceFullscreen", "1");
        shortcut.putExtra("hudMode", String.valueOf(FrameRating.Mode.SIMPLE.ordinal()));
        shortcut.saveData();
    }

    public static final String PLACES = "save_places", FREEZING = "freeze_games";

    /** Switched for all games in the settings; what the places hold stays either way. */
    public static boolean hasPlaces(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PLACES, true);
    }

    public static boolean hasFreezing(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(FREEZING, true);
    }

    /** The last saves of one game, see SaveKeeper. */
    public static File savesFolder(String name) {
        return new File(userDir("Saves/Auto"), cleanName(name));
    }

    public static File userDir(String name) {
        return new File(AppUtils.DIRECTORY_DOWNLOADS, "ShadowDeck/"+name);
    }
}

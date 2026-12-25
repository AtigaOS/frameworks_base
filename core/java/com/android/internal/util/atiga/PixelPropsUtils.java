/*
 * Copyright (C) 2020 The Pixel Experience Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.internal.util.atiga;

import android.os.Build;
import android.os.SystemProperties;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class PixelPropsUtils {

    private static final String TAG = PixelPropsUtils.class.getSimpleName();
    private static final boolean DEBUG = false;

    private static final String PIXEL_PROPS_PROP = "persist.sys.atiga.pixelprops";
    private static final String PIXEL_PROPS_JSON_PROP = "persist.sys.atiga.pixelprops.json";
    private static final String PROPS_JSON_DIR = "/data/spoofing";
    private static final String PROPS_JSON_DEFAULT = "props.json";

    private static final Map<String, Object> propsToChange;
    private static final Map<String, Object> propsToChangePixelXL;
    private static final Map<String, Object> propsToChangePixel3XL;

    private static final String[] packagesToChange = {
            "com.android.vending",
            "com.breel.wallpapers20",
            "com.google.android.apps.customization.pixel",
            "com.google.android.apps.fitness",
            "com.google.android.apps.recorder",
            "com.google.android.apps.subscriptions.red",
            "com.google.android.apps.tachyon",
            "com.google.android.apps.turboadapter",
            "com.google.android.apps.wallpaper.pixel",
            "com.google.android.as",
            "com.google.android.dialer",
            "com.google.android.gms.location.history",
            "com.google.android.inputmethod.latin",
            "com.google.android.soundpicker",
            "com.google.pixel.dynamicwallpapers",
            "com.google.pixel.livewallpaper",
            "com.google.android.apps.safetyhub",
            "com.google.android.apps.turbo",
            "com.google.android.apps.wallpaper",
            "com.google.android.apps.maps",
            "com.google.android.gms",
            "com.google.android.apps.nexuslauncher"
    };

    private static final String[] packagesToChangePixelXL = {
            "com.google.android.apps.photos"
    };

    private static final String[] packagesToChangePixel3XL = {
            "com.google.android.googlequicksearchbox"
    };

    static {
        propsToChange = new HashMap<>();
        propsToChange.put("BRAND", "google");
        propsToChange.put("MANUFACTURER", "Google");
        propsToChange.put("DEVICE", "coral");
        propsToChange.put("PRODUCT", "coral");
        propsToChange.put("MODEL", "Pixel 4 XL");
        propsToChange.put("FINGERPRINT", "google/coral/coral:10/QQ3A.200805.001/6578210:user/release-keys");
        propsToChangePixelXL = new HashMap<>();
        propsToChangePixelXL.put("BRAND", "google");
        propsToChangePixelXL.put("MANUFACTURER", "Google");
        propsToChangePixelXL.put("DEVICE", "marlin");
        propsToChangePixelXL.put("PRODUCT", "marlin");
        propsToChangePixelXL.put("MODEL", "Pixel XL");
        propsToChangePixelXL.put("FINGERPRINT", "google/marlin/marlin:10/QP1A.191005.007.A3/5972272:user/release-keys");
        propsToChangePixel3XL = new HashMap<>();
        propsToChangePixel3XL.put("BRAND", "google");
        propsToChangePixel3XL.put("MANUFACTURER", "Google");
        propsToChangePixel3XL.put("DEVICE", "crosshatch");
        propsToChangePixel3XL.put("PRODUCT", "crosshatch");
        propsToChangePixel3XL.put("MODEL", "Pixel 3 XL");
        propsToChangePixel3XL.put("FINGERPRINT", "google/crosshatch/crosshatch:11/RQ2A.210305.006/7119741:user/release-keys");
    }

    public static void setProps(String packageName) {
        if (packageName == null || !SystemProperties.getBoolean(PIXEL_PROPS_PROP, true)){
            return;
        }
        if (Arrays.asList(packagesToChange).contains(packageName)){
            if (DEBUG){
                Log.d(TAG, "Defining props for: " + packageName);
            }
            for (Map.Entry<String, Object> prop : getProps("default", propsToChange).entrySet()) {
                String key = prop.getKey();
                Object value = prop.getValue();
                // Don't set model if gms
                if (packageName.equals("com.google.android.gms") && key.equals("MODEL")){
                    continue;
                }
                setPropValue(key, value);
            }
        }
        if (Arrays.asList(packagesToChangePixelXL).contains(packageName)){
            if (DEBUG){
                Log.d(TAG, "Defining props for: " + packageName);
            }
            for (Map.Entry<String, Object> prop : getProps("pixel_xl", propsToChangePixelXL).entrySet()) {
                String key = prop.getKey();
                Object value = prop.getValue();
                setPropValue(key, value);
            }
        }
        if (Arrays.asList(packagesToChangePixel3XL).contains(packageName)){
            if (DEBUG){
                Log.d(TAG, "Defining props for: " + packageName);
            }
            for (Map.Entry<String, Object> prop : getProps("pixel_3_xl", propsToChangePixel3XL).entrySet()) {
                String key = prop.getKey();
                Object value = prop.getValue();
                setPropValue(key, value);
            }
        }
        // Set proper indexing fingerprint
        if (packageName.equals("com.google.android.settings.intelligence")){
            setPropValue("FINGERPRINT", Build.CUSTOM_FINGERPRINT);
        }
    }

    private static File getPropsJsonFile() {
        String name = SystemProperties.get(PIXEL_PROPS_JSON_PROP, PROPS_JSON_DEFAULT);
        if (name.isEmpty() || name.contains("/") || name.contains("\\")
                || ".".equals(name) || "..".equals(name)) {
            name = PROPS_JSON_DEFAULT;
        }
        return new File(PROPS_JSON_DIR, name);
    }

    private static Map<String, Object> getProps(String group, Map<String, Object> fallback) {
        final File file = getPropsJsonFile();
        if (!file.canRead()) {
            return fallback;
        }
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
            JSONObject root = new JSONObject(builder.toString());
            JSONObject groupObject = root.optJSONObject(group);
            if (groupObject == null && "default".equals(group)) {
                groupObject = root;
            }
            if (groupObject == null) {
                return fallback;
            }
            Map<String, Object> result = new HashMap<>(fallback);
            Iterator<String> keys = groupObject.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = groupObject.opt(key);
                if (value instanceof String) {
                    result.put(key, value);
                }
            }
            return result;
        } catch (Exception e) {
            Log.w(TAG, "Failed to load props from " + file, e);
            return fallback;
        }
    }

    /**
     * Returns all packages whose process identity is spoofed by {@link #setProps(String)}.
     */
    public static List<String> getSpoofedPackages() {
        List<String> packages = new ArrayList<>();
        packages.addAll(Arrays.asList(packagesToChange));
        packages.addAll(Arrays.asList(packagesToChangePixelXL));
        packages.addAll(Arrays.asList(packagesToChangePixel3XL));
        packages.add("com.google.android.settings.intelligence");
        return packages;
    }

    private static void setPropValue(String key, Object value){
        try {
            if (DEBUG){
                Log.d(TAG, "Defining prop " + key + " to " + value.toString());
            }
            Field field = Build.class.getDeclaredField(key);
            field.setAccessible(true);
            field.set(null, value);
            field.setAccessible(false);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            Log.e(TAG, "Failed to set prop " + key, e);
        }
    }
}

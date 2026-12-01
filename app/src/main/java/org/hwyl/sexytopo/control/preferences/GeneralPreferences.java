package org.hwyl.sexytopo.control.preferences;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import androidx.preference.PreferenceManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.hwyl.sexytopo.control.Log;
import org.hwyl.sexytopo.model.sketch.Colour;
import org.hwyl.sexytopo.model.survey.Licence;
import org.hwyl.sexytopo.model.table.LRUD;

public class GeneralPreferences {

    private static SharedPreferences prefs;

    public static void initialise(Context context) {
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
    }

    private static String getString(String key, String defaultValue) {

        if (prefs == null) { // e.g. during tests
            return defaultValue;
        }

        return prefs.getString(key, defaultValue);
    }

    private static boolean getBoolean(String key, Boolean defaultValue) {

        if (prefs == null) { // e.g. during tests
            return defaultValue;
        }

        boolean value;

        try {
            value = prefs.getBoolean(key, defaultValue);
        } catch (ClassCastException cce) {
            String string = prefs.getString(key, defaultValue.toString());
            value = Boolean.parseBoolean(string);
        }
        return value;
    }

    private static int getInt(String key, Integer defaultValue) {

        if (prefs == null) { // e.g. during tests
            return defaultValue;
        }

        int value = defaultValue;

        try {
            value = prefs.getInt(key, defaultValue);
        } catch (ClassCastException cce) {
            String string = prefs.getString(key, defaultValue.toString());
            try {
                value = Integer.parseInt(string);
            } catch (NumberFormatException nfe) {
                // Keep default
            }
        }

        return value;
    }

    private static float getFloat(String key, float defaultValue) {

        if (prefs == null) { // e.g. during tests
            return defaultValue;
        }

        float value = defaultValue;

        try {
            value = prefs.getFloat(key, defaultValue);
        } catch (ClassCastException cce) {
            String string = prefs.getString(key, null);
            if (string != null) {
                try {
                    value = Float.parseFloat(string);
                } catch (NumberFormatException nfe) {
                    // Keep default
                }
            }
        }

        return value;
    }

    // ********** General ***********

    public static Uri getActiveSurveyUri() {
        String uriString = prefs.getString("pref_active_survey_uri", null);
        if (uriString == null) {
            return null;
        }

        try {
            return Uri.parse(uriString);
        } catch (Exception exception) {
            return null;
        }
    }

    public static void setActiveSurveyUri(Uri uri) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString("pref_active_survey_uri", uri.toString());
        editor.apply();
    }

    public static String getTheme() {
        return getString("pref_theme", "auto");
    }

    public static boolean isDevModeOn() {
        return getBoolean("pref_developer_mode", false);
    }

    public static String getOrientationMode() {
        return getString("pref_orientation", "auto");
    }

    public static boolean isImmersiveModeOn() {
        return getBoolean("pref_immersive_mode", false);
    }

    public static void setImmersiveMode(boolean enabled) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putBoolean("pref_immersive_mode", enabled);
        editor.apply();
    }

    public static boolean isDeletePathFragmentsModeOn() {
        return getBoolean("pref_delete_path_fragments", true);
    }

    public static boolean isHighlightLatestLegModeOn() {
        return getBoolean("pref_highlight_latest_leg", true);
    }

    public static LengthUnit getLengthUnit() {
        return LengthUnit.fromPreferenceValue(getString("pref_length_unit", "metres"));
    }

    // ********** Table ***********

    public static boolean isManualControlsEnabled() {
        return getBoolean("pref_manual_controls", false);
    }

    public static boolean isManualLrudModeOn() {
        return getBoolean("pref_lrud_fields", false);
    }

    public static LRUD.Mode getLrudMode() {
        return LRUD.Mode.fromPreferenceValue(getString("pref_lrud_direction", "survey"));
    }

    public static boolean isDegMinsSecsModeOn() {
        return getBoolean("pref_deg_mins_secs", false);
    }

    public static boolean isIncDegMinsSecsModeOn() {
        return getBoolean("pref_inc_deg_mins_secs", false);
    }

    // ********** Surveying ***********

    public static String getLegAmalgamationAlgorithm() {
        return getString("pref_leg_amalgamation_algorithm", "angular");
    }

    public static float getMaxDistanceDelta() {
        return getFloat("pref_max_distance_delta", 0.05f);
    }

    public static float getMaxAngleDelta() {
        return getFloat("pref_max_angle_delta", 1.7f);
    }

    public static float getMaxEndpointDelta() {
        // Default to the BCRA Grade 5 cell size: all readings should fall within 0.1m of each other
        return getFloat("pref_max_endpoint_delta", 0.1f);
    }

    public static float getMaxPairwiseError() {
        return getFloat("pref_max_pairwise_error", 0.05f);
    }

    public static boolean isHotCornersModeActive() {
        return getBoolean("pref_hot_corners", true);
    }

    public static boolean isTwoFingerModeActive() {
        return getBoolean("pref_two_finger_movement", false);
    }

    public static boolean isLegacyCrossSectionsOn() {
        return getBoolean("pref_legacy_cross_sections", false);
    }

    // ********** Sketching ***********

    public static boolean isAntialiasingModeOn() {
        return getBoolean("pref_anti_alias", true);
    }

    public static float getSketchLineWidthDp() {
        return getFloat("pref_sketch_line_width", 1.5f);
    }

    public static float getStationCrossDiameterDp() {
        return getFloat("pref_station_diameter", 10f);
    }

    public static float getLegStrokeWidthDp() {
        return getFloat("pref_leg_width", 2.0f);
    }

    public static float getSplayStrokeWidthDp() {
        return getFloat("pref_splay_width", 1f);
    }

    public static int getLegendFontSizeSp() {
        return getInt("pref_legend_font_size_sp", 10);
    }

    public static int getLabelFontSizeSp() {
        return getInt("pref_label_font_size_sp", 12);
    }

    public static int getStationLabelFontSizeSp() {
        return getInt("pref_station_label_font_size_sp", 10);
    }

    public static int getTextStartingSizeSp() {
        return getInt("pref_survey_text_tool_font_size_sp", 16);
    }

    public static int getSymbolStartingSizeDp() {
        return getInt("pref_survey_symbol_size", 25);
    }

    public static int getLineOrnamentSizeDp() {
        return getInt("pref_survey_line_ornament_size", 12);
    }

    // ********** Connection ***********

    public static boolean isAutoReconnectOn() {
        return getBoolean("pref_auto_reconnect", false);
    }

    public static void setAutoReconnect(boolean enabled) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putBoolean("pref_auto_reconnect", enabled);
        editor.apply();
    }

    public static int getAutoReconnectWindowMinutes() {
        return getInt("pref_auto_reconnect_window", 15);
    }

    /**
     * Instruments that don't bond aren't in Android's list of paired devices, so SexyTopo remembers
     * them itself. The name is kept because Android doesn't reliably know the name of an unbonded
     * device.
     */
    public static String getRememberedDeviceAddress() {
        return getString("pref_remembered_device_address", null);
    }

    public static String getRememberedDeviceName() {
        return getString("pref_remembered_device_name", null);
    }

    public static void setRememberedDevice(String address, String name) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString("pref_remembered_device_address", address);
        editor.putString("pref_remembered_device_name", name);
        editor.apply();
    }

    public static void forgetRememberedDevice() {
        SharedPreferences.Editor editor = prefs.edit();
        editor.remove("pref_remembered_device_address");
        editor.remove("pref_remembered_device_name");
        editor.apply();
    }

    // ********** Calibration ***********

    public static String getCalibrationAlgorithm() {
        return getString("pref_calibration_algorithm", "linear");
    }

    // ********** Export ***********
    public static Colour getExportSvgBackgroundColour() {
        String colour = getString("pref_export_svg_background", "white");
        Log.i("Colour is " + colour);
        if (colour.equalsIgnoreCase("transparent")) {
            return Colour.TRANSPARENT;
        } else {
            return Colour.WHITE;
        }
    }

    public static int getExportSvgStrokeWidth() {
        return getInt("pref_export_svg_stroke_width", 1);
    }

    public static int getExportSvgLegStrokeWidth() {
        return getInt("pref_export_svg_leg_width", 2);
    }

    public static int getExportSvgSplayStrokeWidth() {
        return getInt("pref_export_svg_splay_width", 1);
    }

    public static boolean isExportSvgLegendEnabled() {
        return getBoolean("pref_export_svg_legend", true);
    }

    public static boolean isExportSvgNorthArrowEnabled() {
        return getBoolean("pref_export_svg_north_arrow", true);
    }

    public static boolean isExportSvgScaleBarEnabled() {
        return getBoolean("pref_export_svg_scale_bar", true);
    }

    public static boolean isExportSvgTeamEnabled() {
        return getBoolean("pref_export_svg_team", true);
    }

    public static boolean isExportSvgCrossSectionsEnabled() {
        return getBoolean("pref_export_svg_cross_sections", true);
    }

    public static boolean isExportSvgSymbolsEnabled() {
        return getBoolean("pref_export_svg_symbols", true);
    }

    public static boolean isExportSvgCentrelineEnabled() {
        return getBoolean("pref_export_svg_centreline", true);
    }

    public static boolean isExportSvgStationsEnabled() {
        return getBoolean("pref_export_svg_stations", true);
    }

    public static boolean isExportSvgSplaysEnabled() {
        return getBoolean("pref_export_svg_splays", true);
    }

    public static boolean isExportSvgGridEnabled() {
        return getBoolean("pref_export_svg_grid", true);
    }

    public static boolean isExportSvgTaglineEnabled() {
        return getBoolean("pref_export_svg_tagline", true);
    }

    public static boolean isExportSvgCopyrightEnabled() {
        return getBoolean("pref_export_svg_copyright", true);
    }

    public static SharedPreferences getRawPreferences() {
        return prefs;
    }

    public static boolean isXviExportSymbolsEnabled() {
        return getBoolean("pref_therion_export_symbols", true);
    }

    public static boolean isXviExportTextEnabled() {
        return getBoolean("pref_therion_export_text", true);
    }

    public static boolean isTherionLineExportEnabled() {
        return getBoolean("pref_therion_export_lines", true);
    }

    public static boolean isTherionAreaExportEnabled() {
        return getBoolean("pref_therion_export_areas", true);
    }

    public static String getTherionLineShape() {
        return getString("pref_therion_export_line_shape", "bezier");
    }

    public static boolean isTherionBezierLineExportEnabled() {
        return getTherionLineShape().equals("bezier");
    }

    public static String getTherionPlanSuffix() {
        return getString("pref_therion_plan_suffix", ".plan");
    }

    public static String getTherionEeSuffix() {
        return getString("pref_therion_ee_suffix", ".ee");
    }

    public static String getTherionXviFolder() {
        return getString("pref_therion_xvi_folder", "");
    }

    public static String getTherionPlanScrapSuffix() {
        return getString("pref_therion_plan_scrap_suffix", "-plan");
    }

    public static String getTherionEeScrapSuffix() {
        return getString("pref_therion_ee_scrap_suffix", "-ee");
    }

    public static boolean isTherionCrossSectionsEnabled() {
        return getBoolean("pref_therion_cross_sections", true);
    }

    public static String getTherionPlanXsSuffix() {
        return getString("pref_therion_plan_xs_suffix", "PX#");
    }

    public static String getTherionEeXsSuffix() {
        return getString("pref_therion_ee_xs_suffix", "EEX#");
    }

    public static String getExportFolderName() {
        return getString("pref_export_folder_name", "Exported");
    }

    public static boolean isExportTypeSubfoldersEnabled() {
        return getBoolean("pref_export_type_subfolders", true);
    }

    // ********** Known Cavers ***********

    private static final String PREF_KNOWN_CAVERS = "pref_known_cavers";

    public static List<String> getKnownCavers() {
        if (prefs == null) return new ArrayList<>();
        Set<String> set = prefs.getStringSet(PREF_KNOWN_CAVERS, new HashSet<>());
        List<String> list = new ArrayList<>(set);
        Collections.sort(list);
        return list;
    }

    public static void addKnownCaver(String name) {
        if (prefs == null || name == null || name.trim().isEmpty()) return;
        Set<String> set = new HashSet<>(prefs.getStringSet(PREF_KNOWN_CAVERS, new HashSet<>()));
        set.add(name.trim());
        prefs.edit().putStringSet(PREF_KNOWN_CAVERS, set).apply();
    }

    public static void removeKnownCaver(String name) {
        if (prefs == null) return;
        Set<String> set = new HashSet<>(prefs.getStringSet(PREF_KNOWN_CAVERS, new HashSet<>()));
        set.remove(name);
        prefs.edit().putStringSet(PREF_KNOWN_CAVERS, set).apply();
    }

    // ********** Copyright ***********

    // The copyright holder given for the most recent trip, seeded onto the next new trip: a caver
    // usually surveys under the same name, or their club's, every time.
    private static final String PREF_LAST_COPYRIGHT_HOLDER = "pref_last_copyright_holder";

    /** The copyright holder used for the most recent trip, or "" if none has been given yet. */
    public static String getLastCopyrightHolder() {
        if (prefs == null) return "";
        return prefs.getString(PREF_LAST_COPYRIGHT_HOLDER, "");
    }

    /** Remembers a copyright holder, to seed the next new trip with. */
    public static void setLastCopyrightHolder(String holder) {
        if (prefs == null || holder == null) return;
        prefs.edit().putString(PREF_LAST_COPYRIGHT_HOLDER, holder.trim()).apply();
    }

    // ********** Licences ***********

    // The licence chosen for the most recent trip, seeded onto the next new trip so a caver
    // surveying under one licence doesn't have to re-pick it every time. Absent until the user
    // has actually chosen one, so no licence is ever applied without having been picked; the
    // empty string is a real value here, meaning "no licence" was deliberately chosen.
    private static final String PREF_LAST_LICENCE = "pref_last_licence";

    // Licences the user has actually used that aren't among the defaults - free text typed into
    // the Trip screen, or names carried in on imported surveys. Kept so they're offered again,
    // exactly like known cavers.
    private static final String PREF_USED_LICENCES = "pref_used_licences";

    // Whether the user has dismissed the card pitching open licences on the Trip screen. Once
    // dismissed it stays dismissed - it's a one-off nudge, not a recurring nag.
    private static final String PREF_LICENCE_HINT_DISMISSED = "pref_licence_hint_dismissed";

    public static boolean isLicenceHintDismissed() {
        return getBoolean(PREF_LICENCE_HINT_DISMISSED, false);
    }

    public static void setLicenceHintDismissed(boolean dismissed) {
        if (prefs == null) return;
        prefs.edit().putBoolean(PREF_LICENCE_HINT_DISMISSED, dismissed).apply();
    }

    /**
     * The licences to offer, in order: the defaults, followed by any others the user has used,
     * sorted. "No licence" is offered last, since it's the fallback rather than a suggestion.
     */
    public static List<String> getLicenceNames() {
        List<String> names = new ArrayList<>(Licence.getDefaultNames());
        names.addAll(getUsedLicences());
        names.add(Licence.NONE);
        return names;
    }

    /** The non-default licences the user has previously used, sorted for a stable ordering. */
    public static List<String> getUsedLicences() {
        if (prefs == null) return new ArrayList<>();
        Set<String> set = prefs.getStringSet(PREF_USED_LICENCES, new HashSet<>());
        List<String> list = new ArrayList<>(set);
        Collections.sort(list);
        return list;
    }

    /**
     * Records a licence as used, so it's offered again in future. Defaults are already offered and
     * so aren't stored; neither is "no licence", which is always offered last.
     */
    public static void addUsedLicence(String name) {
        if (prefs == null || name == null) return;
        String trimmed = name.trim();
        if (trimmed.isEmpty() || Licence.isDefault(trimmed)) return;
        Set<String> set = new HashSet<>(prefs.getStringSet(PREF_USED_LICENCES, new HashSet<>()));
        set.add(trimmed);
        prefs.edit().putStringSet(PREF_USED_LICENCES, set).apply();
    }

    public static void removeUsedLicence(String name) {
        if (prefs == null) return;
        Set<String> set = new HashSet<>(prefs.getStringSet(PREF_USED_LICENCES, new HashSet<>()));
        set.remove(name);
        prefs.edit().putStringSet(PREF_USED_LICENCES, set).apply();
    }

    /**
     * Whether the user has ever chosen a licence. Until they have, new trips start with a blank
     * licence field and the Trip screen asks them to pick one.
     */
    public static boolean hasLastLicence() {
        return prefs != null && prefs.contains(PREF_LAST_LICENCE);
    }

    /**
     * The licence chosen for the most recent trip, or "" if none has been chosen yet - which is
     * also what's returned when the last choice was "no licence".
     */
    public static String getLastLicence() {
        if (prefs == null) return Licence.NONE;
        return prefs.getString(PREF_LAST_LICENCE, Licence.NONE);
    }

    /** Remembers a licence as the latest choice, and adds it to the offered list if it's new. */
    public static void setLastLicence(String name) {
        if (prefs == null || name == null) return;
        String trimmed = name.trim();
        prefs.edit().putString(PREF_LAST_LICENCE, trimmed).apply();
        addUsedLicence(trimmed);
    }
}

package org.hwyl.sexytopo.control.io.thirdparty.therion;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.hwyl.sexytopo.R;
import org.hwyl.sexytopo.control.io.SurveyDirectory;
import org.hwyl.sexytopo.control.io.SurveyFile;
import org.hwyl.sexytopo.control.io.basic.ExportFrameFactory;
import org.hwyl.sexytopo.control.io.thirdparty.survextherion.SurvexTherionFormat;
import org.hwyl.sexytopo.control.io.thirdparty.xvi.XviConstants;
import org.hwyl.sexytopo.control.io.thirdparty.xvi.XviExporter;
import org.hwyl.sexytopo.control.io.translation.Exporter;
import org.hwyl.sexytopo.control.preferences.GeneralPreferences;
import org.hwyl.sexytopo.control.util.TextTools;
import org.hwyl.sexytopo.model.common.Frame;
import org.hwyl.sexytopo.model.geometry.Coord2D;
import org.hwyl.sexytopo.model.geometry.Projection2D;
import org.hwyl.sexytopo.model.geometry.Space;
import org.hwyl.sexytopo.model.sketch.Sketch;
import org.hwyl.sexytopo.model.survey.Survey;

public class TherionExporter extends Exporter {

    private String originalThFileContent = null;
    private String originalTh2PlanFileContent = null;
    private String originalTh2EeFileContent = null;

    private final List<String> th2Files = new ArrayList<>();

    private TherionExportOptions exportOptions = new TherionExportOptions();

    public void setExportOptions(TherionExportOptions options) {
        this.exportOptions = options;
    }

    public TherionExportOptions getExportOptions() {
        return exportOptions;
    }

    public void run(Context context, Survey survey) throws IOException {

        String attribution = getFileAttribution(context);

        // Therion export notes:
        // Therion coordinate system is in traditional graph-style, with positive y going up.

        th2Files.clear();
        readOriginalFilesIfPresent(context, survey);

        String thconfigContent = ThconfigExporter.getContent(survey);
        SurveyFile thconfig = getOutputFile(createFileType(TherionConstants.THCONFIG_EXTENSION));
        thconfig.save(context, attribution + thconfigContent);

        String planSuffix = GeneralPreferences.getTherionPlanSuffix();
        String eeSuffix = GeneralPreferences.getTherionEeSuffix();
        String xviFolder = GeneralPreferences.getTherionXviFolder();

        SurveyFile.SurveyFileType th2PlanType =
                createFileType(buildExtension(planSuffix, TherionConstants.TH2_EXTENSION));
        SurveyFile.SurveyFileType xviPlanType =
                createFileType(buildExtension(planSuffix, XviConstants.XVI_EXTENSION));
        SurveyFile th2PlanFile = getOutputFile(th2PlanType);
        SurveyFile xviPlanFile = getXviOutputFile(context, xviPlanType, xviFolder);

        handleProjection(
                context,
                survey,
                Projection2D.PLAN,
                th2PlanFile,
                xviPlanFile,
                originalTh2PlanFileContent,
                exportOptions.getPlanScrapCount(),
                exportOptions.isStationsInFirstPlanScrap(),
                xviFolder);

        SurveyFile.SurveyFileType th2EeType =
                createFileType(buildExtension(eeSuffix, TherionConstants.TH2_EXTENSION));
        SurveyFile.SurveyFileType xviEeType =
                createFileType(buildExtension(eeSuffix, XviConstants.XVI_EXTENSION));
        SurveyFile th2EeFile = getOutputFile(th2EeType);
        SurveyFile xviEeFile = getXviOutputFile(context, xviEeType, xviFolder);

        handleProjection(
                context,
                survey,
                Projection2D.EXTENDED_ELEVATION,
                th2EeFile,
                xviEeFile,
                originalTh2EeFileContent,
                exportOptions.getEeScrapCount(),
                exportOptions.isStationsInFirstEeScrap(),
                xviFolder);

        String thContent;
        if (originalThFileContent == null) {
            String versionInfo = SurvexTherionFormat.getVersionInfo(context);
            thContent = TherionFormat.getInstance().getContent(survey, th2Files, versionInfo);
        } else {
            thContent =
                    TherionFormat.getInstance()
                            .updateOriginalContent(survey, originalThFileContent, th2Files);
        }
        SurveyFile th = getOutputFile(createFileType(TherionConstants.TH_EXTENSION));
        th.save(context, thContent);
    }

    private SurveyFile.SurveyFileType createFileType(String extension) {
        return new SurveyFile.SurveyFileType(extension, "plain/text");
    }

    private String buildExtension(String suffix, String fileType) {
        if (suffix == null || suffix.isEmpty()) {
            return fileType;
        }
        // If suffix starts with a dot (e.g., ".plan"), preserve it
        // SurveyFile.withExtension will not add another dot if extension starts with "."
        // Result: filename.plan.th2
        if (suffix.startsWith(".")) {
            return suffix + "." + fileType;
        } else if (suffix.endsWith(".")) {
            // Suffix ends with dot already (e.g., "P.")
            // Use "|" marker for direct append (no separator)
            // Result: filenameP.th2
            return "|" + suffix + fileType;
        } else {
            // No leading dot in suffix (e.g., "P")
            // Use "|" marker for direct append (no separator between filename and suffix)
            // Result: filenameP.th2
            return "|" + suffix + "." + fileType;
        }
    }

    private SurveyFile getXviOutputFile(
            Context context, SurveyFile.SurveyFileType fileType, String xviFolder) {
        if (xviFolder == null || xviFolder.trim().isEmpty()) {
            return getOutputFile(fileType);
        }

        SurveyDirectory parent = getParentExportDirectory();
        SurveyDirectory exportDir = getExportDirectory(parent);

        SurveyDirectory.SurveyDirectoryType xviDirType =
                new SurveyDirectory.SurveyDirectoryType(xviFolder);
        SurveyDirectory xviDir = xviDirType.get(exportDir);
        xviDir.ensureExists(context);

        return fileType.get(xviDir);
    }

    private String getXviPathForTh2(String xviFilename, String xviFolder) {
        if (xviFolder == null || xviFolder.trim().isEmpty()) {
            return xviFilename;
        }
        return xviFolder + "/" + xviFilename;
    }

    private void handleProjection(
            Context context,
            Survey survey,
            Projection2D projectionType,
            SurveyFile th2File,
            SurveyFile xviFile,
            String originalFileContent,
            int scrapCount,
            boolean stationsInFirstScrap,
            String xviFolder)
            throws IOException {

        float scale = getScale();

        // Survey-frame coords throughout — the Th2 / XVI exporters flip y at their emit sites.
        Space<Coord2D> space = projectionType.project(survey);

        Sketch sketch = survey.getSketch(projectionType);

        Frame baseFrame = ExportFrameFactory.getExportFrame(survey, projectionType);
        Frame gridFrame = ExportFrameFactory.addBorder(baseFrame);
        Frame outerFrame = ExportFrameFactory.addBorder(gridFrame);

        Frame innerFrame = baseFrame.scale(scale);
        innerFrame.flipVertically();

        gridFrame = gridFrame.scale(scale);
        gridFrame.flipVertically();

        outerFrame = outerFrame.scale(scale);
        outerFrame.flipVertically();

        String xviPathForTh2 = getXviPathForTh2(xviFile.getFilename(), xviFolder);

        String content =
                Th2Exporter.getContent(
                        survey,
                        projectionType,
                        space,
                        xviPathForTh2,
                        innerFrame,
                        outerFrame,
                        scale,
                        scrapCount,
                        stationsInFirstScrap);
        th2File.save(context, content);

        String xviContent = XviExporter.getContent(sketch, space, scale, gridFrame);
        xviFile.save(context, xviContent);

        th2Files.add(th2File.getFilename());
    }

    @Override
    public void showOptionsDialog(Context context, Runnable onReady) {
        Activity activity = (Activity) context;
        View dialogView =
                activity.getLayoutInflater().inflate(R.layout.dialog_therion_export, null);

        EditText planScrapsInput = dialogView.findViewById(R.id.planScrapsInput);
        EditText eeScrapsInput = dialogView.findViewById(R.id.eeScrapsInput);
        CheckBox stationsInPlanCheckbox = dialogView.findViewById(R.id.stationsInPlanCheckbox);
        CheckBox stationsInEeCheckbox = dialogView.findViewById(R.id.stationsInEeCheckbox);
        CheckBox crossSectionsCheckbox = dialogView.findViewById(R.id.therionCrossSectionsCheckbox);
        CheckBox symbolsCheckbox = dialogView.findViewById(R.id.therionSymbolsCheckbox);
        CheckBox linesCheckbox = dialogView.findViewById(R.id.therionLinesCheckbox);
        TextView lineShapeLabel = dialogView.findViewById(R.id.therionLineShapeLabel);
        Spinner lineShapeSpinner = dialogView.findViewById(R.id.therionLineShapeSpinner);
        CheckBox areasCheckbox = dialogView.findViewById(R.id.therionAreasCheckbox);
        CheckBox textCheckbox = dialogView.findViewById(R.id.therionTextCheckbox);

        crossSectionsCheckbox.setChecked(GeneralPreferences.isTherionCrossSectionsEnabled());
        symbolsCheckbox.setChecked(GeneralPreferences.isXviExportSymbolsEnabled());
        linesCheckbox.setChecked(GeneralPreferences.isTherionLineExportEnabled());
        List<String> lineShapeValues =
                Arrays.asList(
                        context.getResources()
                                .getStringArray(R.array.therion_export_line_shape_values));
        lineShapeSpinner.setSelection(
                Math.max(0, lineShapeValues.indexOf(GeneralPreferences.getTherionLineShape())));
        // line shape only applies to exported lines
        setLineShapeEnabled(lineShapeLabel, lineShapeSpinner, linesCheckbox.isChecked());
        linesCheckbox.setOnCheckedChangeListener(
                (button, isChecked) ->
                        setLineShapeEnabled(lineShapeLabel, lineShapeSpinner, isChecked));
        areasCheckbox.setChecked(GeneralPreferences.isTherionAreaExportEnabled());
        textCheckbox.setChecked(GeneralPreferences.isXviExportTextEnabled());

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.therion_export_dialog_title)
                .setView(dialogView)
                .setPositiveButton(
                        R.string.ok,
                        (dialog, which) -> {
                            int planScraps = parseIntSafe(planScrapsInput.getText().toString(), 1);
                            int eeScraps = parseIntSafe(eeScrapsInput.getText().toString(), 1);
                            boolean stationsInPlan = stationsInPlanCheckbox.isChecked();
                            boolean stationsInEe = stationsInEeCheckbox.isChecked();

                            exportOptions =
                                    new TherionExportOptions(
                                            planScraps, eeScraps, stationsInPlan, stationsInEe);
                            saveOptions(
                                    crossSectionsCheckbox.isChecked(),
                                    symbolsCheckbox.isChecked(),
                                    linesCheckbox.isChecked(),
                                    lineShapeValues.get(lineShapeSpinner.getSelectedItemPosition()),
                                    areasCheckbox.isChecked(),
                                    textCheckbox.isChecked());
                            onReady.run();
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void setLineShapeEnabled(TextView label, Spinner spinner, boolean enabled) {
        label.setEnabled(enabled);
        spinner.setEnabled(enabled);
    }

    private static void saveOptions(
            boolean crossSections,
            boolean symbols,
            boolean lines,
            String lineShape,
            boolean areas,
            boolean text) {
        SharedPreferences prefs = GeneralPreferences.getRawPreferences();
        if (prefs == null) {
            return;
        }
        prefs.edit()
                .putBoolean("pref_therion_cross_sections", crossSections)
                .putBoolean("pref_therion_export_symbols", symbols)
                .putBoolean("pref_therion_export_lines", lines)
                .putString("pref_therion_export_line_shape", lineShape)
                .putBoolean("pref_therion_export_areas", areas)
                .putBoolean("pref_therion_export_text", text)
                .apply();
    }

    private static int parseIntSafe(String value, int defaultValue) {
        try {
            int parsed = Integer.parseInt(value.trim());
            return Math.max(1, parsed);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    @Override
    public String getExportTypeName(Context context) {
        return context.getString(R.string.third_party_therion);
    }

    @Override
    protected String getExportDirectoryName() {
        return "therion";
    }

    @SuppressWarnings("UnnecessaryLocalVariable")
    public static float getScale() {
        final float PLAN_DPI = 200;
        final float PLAN_SCALE = 100;
        final float CENTIMETRES_PER_METRE = 2.54f;
        final float scale = 100 * PLAN_DPI / (CENTIMETRES_PER_METRE * PLAN_SCALE);
        return scale;
    }

    private void readOriginalFilesIfPresent(Context context, Survey survey) {
        // Code currently sacrificed on the altar of trying to get SexyTopo working
        // with scoped storage :/
    }

    private String getFileAttribution(Context context) {
        return TherionFormat.getInstance().getCommentChar()
                + " "
                + TextTools.getFileAttribution(context)
                + "\n\n";
    }
}

package org.hwyl.sexytopo.control.activity;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RectShape;
import android.graphics.drawable.shapes.RoundRectShape;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.Menu;
import android.view.MenuItem;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.PopupMenu;
import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import org.apache.commons.lang3.ArrayUtils;
import org.hwyl.sexytopo.R;
import org.hwyl.sexytopo.SexyTopoConstants;
import org.hwyl.sexytopo.control.preferences.SketchPreferences;
import org.hwyl.sexytopo.control.sketch.CompassView;
import org.hwyl.sexytopo.control.sketch.SketchView;
import org.hwyl.sexytopo.control.survey.SurveyStats;
import org.hwyl.sexytopo.control.table.LegDialogs;
import org.hwyl.sexytopo.model.geometry.Coord2D;
import org.hwyl.sexytopo.model.geometry.Projection2D;
import org.hwyl.sexytopo.model.geometry.Space;
import org.hwyl.sexytopo.model.sketch.AreaType;
import org.hwyl.sexytopo.model.sketch.AutoColour;
import org.hwyl.sexytopo.model.sketch.BrushColour;
import org.hwyl.sexytopo.model.sketch.Colour;
import org.hwyl.sexytopo.model.sketch.CrossSection;
import org.hwyl.sexytopo.model.sketch.CrossSectionDetail;
import org.hwyl.sexytopo.model.sketch.LineDetail;
import org.hwyl.sexytopo.model.sketch.LineType;
import org.hwyl.sexytopo.model.sketch.Sketch;
import org.hwyl.sexytopo.model.sketch.SketchTool;
import org.hwyl.sexytopo.model.sketch.Symbol;
import org.hwyl.sexytopo.model.survey.Station;
import org.hwyl.sexytopo.model.survey.Survey;

public abstract class SketchActivity extends SurveyEditorActivity
        implements View.OnClickListener, PopupMenu.OnMenuItemClickListener, SensorEventListener {

    private static final float ZOOM_INCREMENT = 1.1f;
    private static final float ZOOM_DECREMENT = 0.9f;

    /** Thickness in pixels of the bar under the line button's icon. */
    private static final int SELECTION_BASELINE_THICKNESS = 6;

    private static final int[] SKETCH_BUTTON_IDS =
            new int[] {
                R.id.buttonLine,
                R.id.buttonArea,
                R.id.buttonErase,
                R.id.buttonSymbol,
                R.id.buttonUndo,
                R.id.buttonRedo,
                R.id.buttonBlack,
                R.id.buttonBrown,
                R.id.buttonGrey,
                R.id.buttonRed,
                R.id.buttonOrange,
                R.id.buttonBlue,
                R.id.buttonGreen,
                R.id.buttonPurple
            };

    private static final int[] CONTROL_BUTTON_IDS =
            new int[] {R.id.buttonMove, R.id.buttonZoomIn, R.id.buttonZoomOut, R.id.buttonMenu};

    private static final int[] BUTTON_IDS =
            ArrayUtils.addAll(SKETCH_BUTTON_IDS, CONTROL_BUTTON_IDS);

    private SketchView sketchView;
    private CompassView compassView;

    private SensorManager sensorManager;
    private Sensor rotationSensor;

    private BroadcastReceiver updatedReceiver;
    private BroadcastReceiver createdReceiver;

    private int buttonHighlightColour = Colour.RED.intValue;

    private boolean symbolToolbarOpenedOnce = false;
    private boolean lineTypeToolbarOpenedOnce = false;
    private boolean areaTypeToolbarOpenedOnce = false;

    // the pop-up toolbars above the sketch toolbar; at most one is open at a time
    private static final int[] POP_UP_TOOLBAR_IDS =
            new int[] {R.id.symbolToolbar, R.id.lineTypeToolbar, R.id.areaTypeToolbar};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        updatedReceiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        syncWithSurvey();
                    }
                };

        createdReceiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        handleAutoRecentre();
                    }
                };

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        }

        setContentView(R.layout.activity_sketch);
        setupMaterialToolbar();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        applyEdgeToEdgeInsets(R.id.rootLayout, true, true);

        for (int id : BUTTON_IDS) {
            View button = findViewById(id);
            button.setOnClickListener(this);
        }

        sketchView = findViewById(R.id.sketchView);
        sketchView.setActivity(this);
        compassView = findViewById(R.id.compassView);

        // Needs to be threaded so it is only run once we know height and width
        sketchView.post(this::setViewLocation);
    }

    private void handleAutoRecentre() {
        if (SketchPreferences.Toggle.AUTO_RECENTRE.isOn()) {
            sketchView.centreViewOnActiveStation();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        registerReceivers();
        syncWithSurvey();

        intialiseActivity();
        initialiseSketchView();
        initialiseCompass();
        initialiseSymbolToolbar();
        initialiseLineTypeToolbar();
        initialiseAreaTypeToolbar();
        initialiseTools();

        setSketchButtonsStatus();
    }

    public void onPause() {
        super.onPause();
        unregisterCompassSensor();
        unregisterReceivers();
    }

    private void initialiseCompass() {
        compassView.initialise();
        showOrHideCompass();
    }

    /**
     * Show the compass if it's switched on and the view has one, listening to the sensor only while
     * it's shown.
     */
    private void showOrHideCompass() {
        boolean isShown = SketchPreferences.Toggle.SHOW_COMPASS.isOn() && sketchView.hasCompass();
        compassView.setVisibility(isShown ? View.VISIBLE : View.GONE);
        unregisterCompassSensor();
        if (isShown) {
            registerCompassSensor();
        }
    }

    private void registerCompassSensor() {
        if (sensorManager != null && rotationSensor != null) {
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI);
        }
    }

    private void unregisterCompassSensor() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            float[] rotMatrix = new float[9];
            SensorManager.getRotationMatrixFromVector(rotMatrix, event.values);

            int axisX = SensorManager.AXIS_X;
            int axisY = SensorManager.AXIS_Y;
            int rotation = getWindowManager().getDefaultDisplay().getRotation();
            switch (rotation) {
                case Surface.ROTATION_90:
                    axisX = SensorManager.AXIS_Y;
                    axisY = SensorManager.AXIS_MINUS_X;
                    break;
                case Surface.ROTATION_180:
                    axisX = SensorManager.AXIS_MINUS_X;
                    axisY = SensorManager.AXIS_MINUS_Y;
                    break;
                case Surface.ROTATION_270:
                    axisX = SensorManager.AXIS_MINUS_Y;
                    axisY = SensorManager.AXIS_X;
                    break;
                default:
                    break;
            }

            float[] remapped = new float[9];
            SensorManager.remapCoordinateSystem(rotMatrix, axisX, axisY, remapped);
            float[] orientation = new float[3];
            SensorManager.getOrientation(remapped, orientation);
            float azimuthDeg = (float) Math.toDegrees(orientation[0]);
            compassView.setAzimuth(azimuthDeg);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private void registerReceivers() {
        LocalBroadcastManager broadcastManager = LocalBroadcastManager.getInstance(this);
        broadcastManager.registerReceiver(
                updatedReceiver, new IntentFilter(SexyTopoConstants.SURVEY_UPDATED_EVENT));
        broadcastManager.registerReceiver(
                createdReceiver, new IntentFilter(SexyTopoConstants.NEW_STATION_CREATED_EVENT));
    }

    private void unregisterReceivers() {
        LocalBroadcastManager broadcastManager = LocalBroadcastManager.getInstance(this);
        broadcastManager.unregisterReceiver(updatedReceiver);
        broadcastManager.unregisterReceiver(createdReceiver);
    }

    private void setViewLocation() {
        Bundle bundle = getIntent().getExtras();
        if (bundle != null && bundle.getString(SexyTopoConstants.JUMP_TO_STATION) != null) {
            String requestedStationName = bundle.getString(SexyTopoConstants.JUMP_TO_STATION);
            Station requestedStation = getSurvey().getStationByName(requestedStationName);
            sketchView.centreViewOnStation(requestedStation);
        } else {
            sketchView.centreViewOnActiveStation();
        }
    }

    private void intialiseActivity() {
        buttonHighlightColour = ContextCompat.getColor(this, R.color.buttonHighlight);
    }

    private void initialiseSketchView() {
        sketchView.initialisePaint();
        sketchView.setProjectionType(getProjectionType());

        boolean isDarkModeActive = isDarkModeActive();
        sketchView.setIsDarkModeActive(isDarkModeActive);
    }

    @Override
    public void syncWithSurvey() {
        Survey survey = getSurvey();
        sketchView.setSurvey(survey);
        sketchView.setSketch(getSketch(survey));
        sketchView.setProjection(getProjection(survey));
        sketchView.checkForChangedSurvey();
        float surveyLength = SurveyStats.calcTotalLength(survey);
        float surveyHeight = SurveyStats.calcHeightRange(survey);
        sketchView.setCachedStats(surveyLength, surveyHeight);
        sketchView.invalidate();
    }

    /**
     * Offer to open a linked survey the user tapped on, in place of the one being worked on. It
     * opens in this view, so a tap in the elevation stays in the elevation.
     */
    public void requestOpenLinkedSurvey(Survey linkedSurvey) {
        MaterialAlertDialogBuilder builder =
                new MaterialAlertDialogBuilder(this)
                        .setTitle(
                                getString(
                                        R.string.sketch_open_linked_survey_title,
                                        linkedSurvey.getName()))
                        .setPositiveButton(
                                R.string.sketch_open_linked_survey_confirm,
                                (dialog, which) -> loadSurveyInPlace(linkedSurvey.getDirectory()))
                        .setNegativeButton(R.string.cancel, null);
        if (!getSurvey().isSaved()) {
            builder.setMessage(R.string.file_warning_survey_not_saved);
        }
        builder.show();
    }

    /** The sketch this activity shows, from the survey being worked on. */
    public Sketch getSketch() {
        return getSketch(getSurvey());
    }

    /**
     * The sketch this activity's view shows for the given survey: its plan sketch in the plan, and
     * so on. This takes a survey because linked surveys are drawn with their own sketches.
     */
    public Sketch getSketch(Survey survey) {
        return survey.getSketch(getProjectionType());
    }

    public Space<Coord2D> getProjection(Survey survey) {
        return getProjectionType().project(survey);
    }

    public abstract Projection2D getProjectionType();

    @Override
    public void onClick(View view) {
        int id = view.getId();
        handleAction(id);
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        super.onPrepareOptionsMenu(menu);
        updateUndoRedoItems(menu);
        MenuItem flipLastLineItem = menu.findItem(R.id.action_flip_last_line);
        if (flipLastLineItem != null) {
            flipLastLineItem.setEnabled(true);
        }
        return true;
    }

    /**
     * The action bar menu is only prepared when it is invalidated, not each time it opens, so the
     * Edit submenu refreshes Undo and Redo against the sketch history as it is shown.
     */
    @Override
    public boolean onMenuOpened(int featureId, @NonNull Menu menu) {
        updateUndoRedoItems(menu);
        return super.onMenuOpened(featureId, menu);
    }

    private void updateUndoRedoItems(Menu menu) {
        MenuItem undoSketchItem = menu.findItem(R.id.action_undo_sketch);
        if (undoSketchItem != null) {
            undoSketchItem.setEnabled(sketchView.canUndo());
        }
        MenuItem redoSketchItem = menu.findItem(R.id.action_redo_sketch);
        if (redoSketchItem != null) {
            redoSketchItem.setEnabled(sketchView.canRedo());
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_undo_sketch) {
            sketchView.undo();
            return true;
        } else if (itemId == R.id.action_redo_sketch) {
            sketchView.redo();
            return true;
        } else if (itemId == R.id.action_flip_last_line) {
            flipLastLine();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /**
     * Reverses the most recently drawn typed line, flipping which side its ticks fall on. Meant for
     * the case where a pit or chimney came out ticked on the wrong side: one menu tap fixes it
     * instead of undoing and redrawing the other way.
     */
    private void flipLastLine() {
        Sketch sketch = getSketch(getSurvey());
        LineDetail toFlip = sketch.getMostRecentOrientedPath();
        if (toFlip == null) {
            showSimpleToast(R.string.tools_flip_last_line_none);
            return;
        }
        sketch.flipLineDetail(toFlip);
        sketchView.invalidate();
    }

    public boolean onMenuItemClick(MenuItem item) {
        int itemId = item.getItemId();

        // this has to be a big hairy if-else chain instead of a switch statement
        // (itemId is no longer a constant in later Android versions)
        if (itemId == R.id.buttonSnapToLines) {
            SketchPreferences.Toggle.SNAP_TO_LINES.set(!item.isChecked());
            return true;
        } else if (itemId == R.id.buttonShowGrid) {
            SketchPreferences.Toggle.SHOW_GRID.set(!item.isChecked());
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonShowCompass) {
            boolean turningOn = !item.isChecked();
            SketchPreferences.Toggle.SHOW_COMPASS.set(turningOn);
            showOrHideCompass();
            return true;
        } else if (itemId == R.id.buttonFadeNonActive) {
            SketchPreferences.Toggle.FADE_NON_ACTIVE.set(!item.isChecked());
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonShowSplays) {
            SketchPreferences.Toggle.SHOW_SPLAYS.set(!item.isChecked());
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonShowXSections) {
            SketchPreferences.Toggle.SHOW_X_SECTIONS.set(!item.isChecked());
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonShowSketch) {
            SketchPreferences.Toggle.SHOW_SKETCH.set(!item.isChecked());
            setSketchButtonsStatus();
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonShowStationLabels) {
            SketchPreferences.Toggle.SHOW_STATION_LABELS.set(!item.isChecked());
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonShowConnections) {
            SketchPreferences.Toggle.SHOW_CONNECTIONS.set(!item.isChecked());
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonAutoRecentre) {
            SketchPreferences.Toggle.AUTO_RECENTRE.set(!item.isChecked());
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonBlueWater || itemId == R.id.buttonBrownMud) {
            SketchPreferences.Toggle toggle =
                    itemId == R.id.buttonBlueWater
                            ? SketchPreferences.Toggle.BLUE_WATER
                            : SketchPreferences.Toggle.BROWN_MUD;
            toggle.set(!item.isChecked());
            // the area and symbol icons follow the setting
            initialiseAreaTypeToolbar();
            selectAreaType(SketchPreferences.getSelectedAreaType());
            initialiseSymbolToolbar();
            selectSymbol(SketchPreferences.getSelectedSymbol());
            return true;
        } else if (itemId == R.id.buttonClipToWalls) {
            SketchPreferences.Toggle.CLIP_TO_WALLS.set(!item.isChecked());
            return true;
        } else if (itemId == R.id.buttonAutoOrientation) {
            SketchPreferences.Toggle.AUTO_ORIENTATION.set(!item.isChecked());
            return true;
        } else if (itemId == R.id.buttonPinchToZoom) {
            SketchPreferences.Toggle.PINCH_TO_ZOOM.set(!item.isChecked());
            return true;
        } else {
            return handleAction(itemId);
        }
    }

    private void setSketchButtonsStatus() {

        if (isDarkModeActive()) {
            ImageButton blackButton = findViewById(R.id.buttonBlack);
            blackButton.setImageResource(R.drawable.white);
        }

        boolean isEnabled = SketchPreferences.Toggle.SHOW_SKETCH.isOn();
        for (int id : SKETCH_BUTTON_IDS) {
            ImageButton button = findViewById(id);
            button.setEnabled(isEnabled);
        }

        if (!isEnabled) {
            sketchView.setSketchTool(SketchTool.MOVE);
        }
    }

    public boolean handleAction(int itemId) {

        SketchView sketchView = findViewById(R.id.sketchView);
        sketchView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);

        SketchTool alreadySelectedTool = sketchView.getSketchTool();

        // ********** Handle special commands **********

        if (itemId == R.id.buttonZoomIn) {
            sketchView.adjustZoomBy(ZOOM_INCREMENT);
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonZoomOut) {
            sketchView.adjustZoomBy(ZOOM_DECREMENT);
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonUndo) {
            sketchView.undo();
            return true;
        } else if (itemId == R.id.buttonRedo) {
            sketchView.redo();
            return true;
        } else if (itemId == R.id.buttonMenu) {
            openDisplayMenu();
            return true;
        } else if (itemId == R.id.buttonCentreView) {
            sketchView.centreViewOnActiveStation();
            sketchView.invalidate();
            return true;
        } else if (itemId == R.id.buttonDeleteLastLeg) {
            getSurvey().undoAddLeg();
            syncWithSurvey();
            return true;
        }

        // ********** General colour selection **********

        for (BrushColour brushColour : BrushColour.values()) {
            if (brushColour.getId() == itemId) {
                selectBrushColour(brushColour);
                if (!sketchView.getSketchTool().usesColour()) {
                    selectSketchTool(SketchTool.LINE);
                }
                return true;
            }
        }

        // ********** Handle special symbol logic **********

        if (itemId == R.id.buttonSymbol) {
            boolean wasAlreadyInSymbolMode = alreadySelectedTool == SketchTool.SYMBOL;
            selectSketchTool(SketchTool.SYMBOL);
            // Open the symbol toolbar the first time ever (to teach the user it's there)
            // and toggle it whenever the symbol tool is tapped while already active.
            if (!symbolToolbarOpenedOnce || wasAlreadyInSymbolMode) {
                symbolToolbarOpenedOnce = true;
                togglePopUpToolbar(R.id.symbolToolbar);
            }
            return true;
        }

        for (Symbol symbol : Symbol.values()) {
            if (itemId == symbol.getButtonViewId()) {
                showNameIfReselected(itemId, symbol == SketchPreferences.getSelectedSymbol());
                selectSketchTool(SketchTool.SYMBOL);
                selectSymbol(symbol);
                return true;
            }
        }

        // ********** Handle special line type logic **********

        if (itemId == R.id.buttonLine) {
            boolean wasAlreadyInLineMode = alreadySelectedTool == SketchTool.LINE;
            selectSketchTool(SketchTool.LINE);
            // Mirrors the symbol toolbar: open the first time ever, then toggle whenever the
            // line tool is tapped while already active.
            if (!lineTypeToolbarOpenedOnce || wasAlreadyInLineMode) {
                lineTypeToolbarOpenedOnce = true;
                togglePopUpToolbar(R.id.lineTypeToolbar);
            }
            return true;
        }

        for (LineType lineType : LineType.values()) {
            if (itemId == lineType.getButtonViewId()) {
                showNameIfReselected(itemId, lineType == SketchPreferences.getSelectedLineType());
                selectSketchTool(SketchTool.LINE);
                selectLineType(lineType);
                return true;
            }
        }

        // ********** Handle special area type logic **********

        if (itemId == R.id.buttonArea) {
            boolean wasAlreadyInAreaMode = alreadySelectedTool == SketchTool.AREA;
            selectSketchTool(SketchTool.AREA);
            // Mirrors the symbol toolbar: open the first time ever, then toggle whenever the
            // area tool is tapped while already active.
            if (!areaTypeToolbarOpenedOnce || wasAlreadyInAreaMode) {
                areaTypeToolbarOpenedOnce = true;
                togglePopUpToolbar(R.id.areaTypeToolbar);
            }
            return true;
        }

        for (AreaType areaType : AreaType.values()) {
            if (itemId == areaType.getButtonViewId()) {
                showNameIfReselected(itemId, areaType == SketchPreferences.getSelectedAreaType());
                selectSketchTool(SketchTool.AREA);
                selectAreaType(areaType);
                return true;
            }
        }

        // ********** Handle generic sketch tools **********

        for (SketchTool sketchTool : SketchTool.values()) {
            if (sketchTool.getId() == itemId) {
                selectSketchTool(sketchTool);
                return true;
            }
        }

        return false;
    }

    /**
     * Several picker icons look alike, so tapping the already-selected one again shows its name, as
     * a long press does.
     */
    private void showNameIfReselected(int buttonViewId, boolean alreadySelected) {
        if (alreadySelected) {
            findViewById(buttonViewId).performLongClick();
        }
    }

    private void openDisplayMenu() {

        View view = findViewById(R.id.buttonMenu);
        PopupMenu popup = new PopupMenu(this, view);
        Menu menu = popup.getMenu();
        popup.getMenuInflater().inflate(R.menu.drawing, menu);
        popup.setOnMenuItemClickListener(this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            menu.setGroupDividerEnabled(true);
        }

        for (SketchPreferences.Toggle toggle : SketchPreferences.Toggle.values()) {
            int controlId = toggle.getControlId();
            MenuItem menuItem = menu.findItem(controlId);
            menuItem.setChecked(toggle.isOn());
        }

        popup.show();
    }

    private void initialiseSymbolToolbar() {
        GridLayout buttonPanel =
                preparePickerPanel(R.id.symbolToolbarButtonPanel, Symbol.values().length);
        for (Symbol symbol : Symbol.values()) {
            AutoColour autoColour = symbol.getAutoColour();
            Drawable icon =
                    autoColour.isOn()
                            ? applyAutoColour(symbol.createDrawable(), autoColour)
                            : tintPickerIcon(symbol.createDrawable());
            buttonPanel.addView(
                    createPickerButton(symbol.getButtonViewId(), icon, symbol.getName()));
        }
    }

    private void initialiseLineTypeToolbar() {
        GridLayout buttonPanel =
                preparePickerPanel(R.id.lineTypeToolbarButtonPanel, LineType.values().length);
        for (LineType lineType : LineType.values()) {
            buttonPanel.addView(
                    createPickerButton(
                            lineType.getButtonViewId(),
                            tintPickerIcon(
                                    AppCompatResources.getDrawable(this, lineType.getDrawableId())),
                            getString(lineType.getStringId())));
        }
    }

    /**
     * Empties one of the pop-up pickers and sets it up as a grid with as many columns as fit across
     * the screen, so that every item can be seen at once without scrolling. The columns are then
     * evened out so the last row isn't left nearly empty.
     */
    private GridLayout preparePickerPanel(int panelId, int itemCount) {
        GridLayout buttonPanel = findViewById(panelId);
        buttonPanel.removeAllViews();

        int buttonSize = getResources().getDimensionPixelSize(R.dimen.picker_button_size);
        int maxColumns = Math.max(1, getPickerPanelWidth() / buttonSize);
        int rows = (itemCount + maxColumns - 1) / maxColumns;
        int columns = (itemCount + rows - 1) / rows;
        buttonPanel.setColumnCount(columns);
        return buttonPanel;
    }

    /**
     * The width the pickers have to fill. In landscape they sit between the vertical action bar and
     * the two side toolbars, so those are taken off the screen width.
     */
    private int getPickerPanelWidth() {
        int width = getResources().getDisplayMetrics().widthPixels;
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            TypedValue actionBarSize = new TypedValue();
            if (getTheme()
                    .resolveAttribute(
                            androidx.appcompat.R.attr.actionBarSize, actionBarSize, true)) {
                width -=
                        TypedValue.complexToDimensionPixelSize(
                                actionBarSize.data, getResources().getDisplayMetrics());
            }
            width -= 2 * getResources().getDimensionPixelSize(R.dimen.sketch_side_toolbar_width);
        }
        return width;
    }

    private ImageButton createPickerButton(int viewId, Drawable drawable, String name) {
        int buttonSize = getResources().getDimensionPixelSize(R.dimen.picker_button_size);
        int padding = Math.round(buttonSize * 0.12f);

        ImageButton button = new ImageButton(this);
        button.setId(viewId);
        button.setLayoutParams(
                new GridLayout.LayoutParams(new ViewGroup.LayoutParams(buttonSize, buttonSize)));
        button.setBackgroundResource(R.drawable.picker_button_background);
        button.setPadding(padding, padding, padding, padding);
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        button.setImageDrawable(drawable);
        button.setContentDescription(name);
        TooltipCompat.setTooltipText(button, name);
        button.setOnClickListener(this);
        return button;
    }

    private void selectLineType(LineType lineType) {
        SketchPreferences.setSelectedLineType(lineType);

        for (LineType l : LineType.values()) {
            findViewById(l.getButtonViewId()).setSelected(l == lineType);
        }

        ImageButton lineButton = findViewById(R.id.buttonLine);
        lineButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
        lineButton.setImageDrawable(
                addSelectionBaseline(
                        AppCompatResources.getDrawable(this, lineType.getDrawableId())));

        sketchView.setLineType(lineType);
    }

    private void initialiseAreaTypeToolbar() {
        GridLayout buttonPanel =
                preparePickerPanel(R.id.areaTypeToolbarButtonPanel, AreaType.values().length);
        for (AreaType areaType : AreaType.values()) {
            Drawable icon = getAreaTypeIcon(areaType, areaType.getFillDrawableId());
            if (!areaType.getAutoColour().isOn()) {
                tintPickerIcon(icon);
            }
            buttonPanel.addView(
                    createPickerButton(
                            areaType.getButtonViewId(), icon, getString(areaType.getStringId())));
        }
    }

    private void selectAreaType(AreaType areaType) {
        SketchPreferences.setSelectedAreaType(areaType);

        for (AreaType a : AreaType.values()) {
            findViewById(a.getButtonViewId()).setSelected(a == areaType);
        }

        ImageButton areaButton = findViewById(R.id.buttonArea);
        areaButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
        areaButton.setImageDrawable(
                new LayerDrawable(
                        new Drawable[] {
                            getAreaTypeIcon(areaType, areaType.getDrawableId()),
                            AppCompatResources.getDrawable(this, R.drawable.area_outline)
                        }));

        sketchView.setAreaType(areaType);
    }

    /** One of an area type's icons, in its auto colour if it has one. */
    private Drawable getAreaTypeIcon(AreaType areaType, int drawableId) {
        return applyAutoColour(
                AppCompatResources.getDrawable(this, drawableId), areaType.getAutoColour());
    }

    /**
     * Colours an icon in its auto colour (blue for water, brown for mud) if that mode is on, to
     * match how the feature will be drawn. Otherwise the icon is left as it is.
     */
    private Drawable applyAutoColour(Drawable drawable, AutoColour autoColour) {
        Drawable coloured = drawable.mutate();
        if (autoColour.isOn()) {
            coloured.setColorFilter(
                    new PorterDuffColorFilter(
                            autoColour.getColour().getDrawColour(isDarkModeActive()).intValue,
                            PorterDuff.Mode.SRC_IN));
        }
        return coloured;
    }

    /**
     * Colours a picker icon to suit the theme: the icons are drawn in black, which would vanish
     * against the dark picker background in dark mode.
     */
    private Drawable tintPickerIcon(Drawable drawable) {
        Drawable tinted = drawable.mutate();
        tinted.setColorFilter(
                new PorterDuffColorFilter(
                        ContextCompat.getColor(this, R.color.pickerIcon), PorterDuff.Mode.SRC_IN));
        return tinted;
    }

    /** Opens or closes one of the pop-up toolbars; opening it closes any other that is open. */
    private void togglePopUpToolbar(int toolbarId) {
        boolean open = findViewById(toolbarId).getVisibility() != View.VISIBLE;
        for (int id : POP_UP_TOOLBAR_IDS) {
            View toolbar = findViewById(id);
            toolbar.setVisibility(id == toolbarId && open ? View.VISIBLE : View.GONE);
        }
    }

    private void selectSymbol(Symbol symbol) {
        SketchPreferences.setSelectedSymbol(symbol);

        for (Symbol s : Symbol.values()) {
            findViewById(s.getButtonViewId()).setSelected(s == symbol);
        }

        ImageButton symbolButton = findViewById(R.id.buttonSymbol);
        symbolButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
        symbolButton.setImageDrawable(
                addSelectionBorder(
                        applyAutoColour(symbol.createDrawable(), symbol.getAutoColour())));

        sketchView.setCurrentSymbol(symbol);
    }

    /**
     * Wraps a toolbar drawable in the box used to show what is currently selected on the symbol
     * button.
     *
     * <p>The box is given an explicit size rather than being allowed to take the size of the
     * drawable it wraps, so that it stays the same whatever is selected.
     */
    private Drawable addSelectionBorder(Drawable drawable) {
        ShapeDrawable border =
                new ShapeDrawable(
                        new RoundRectShape(new float[] {5, 5, 5, 5, 5, 5, 5, 5}, null, null));
        border.getPaint().setColor(Color.BLACK);
        border.getPaint().setStyle(Paint.Style.STROKE);
        border.getPaint().setStrokeWidth(10);

        int size = getSelectionFrameSize();
        border.setIntrinsicWidth(size);
        border.setIntrinsicHeight(size);

        LayerDrawable layers = new LayerDrawable(new Drawable[] {drawable, border});
        layers.setLayerSize(0, size, size);
        layers.setLayerSize(1, size, size);
        return layers;
    }

    /**
     * Puts a bar under a toolbar drawable to show what is currently selected on the line button.
     * This is a bar rather than the box used on the symbol button, so the two buttons are easy to
     * tell apart, and the line icon keeps the full size of the button.
     */
    private Drawable addSelectionBaseline(Drawable drawable) {
        ShapeDrawable baseline = new ShapeDrawable(new RectShape());
        baseline.getPaint().setColor(Color.BLACK);

        int size = getSelectionFrameSize();
        LayerDrawable layers = new LayerDrawable(new Drawable[] {drawable, baseline});
        layers.setLayerSize(0, size, size);
        layers.setLayerInsetTop(1, size - SELECTION_BASELINE_THICKNESS);
        layers.setLayerSize(1, size, SELECTION_BASELINE_THICKNESS);
        return layers;
    }

    private int getSelectionFrameSize() {
        return Math.round(getResources().getDimension(R.dimen.toolbar_button_height));
    }

    private void initialiseTools() {
        SketchTool selected = SketchPreferences.getSelectedSketchTool();
        selectSketchTool(selected);

        BrushColour brushColour = SketchPreferences.getSelectedBrushColour();
        selectBrushColour(brushColour);

        Symbol.setResources(getResources());
        Symbol selectedSymbol = SketchPreferences.getSelectedSymbol();
        selectSymbol(selectedSymbol);

        LineType selectedLineType = SketchPreferences.getSelectedLineType();
        selectLineType(selectedLineType);

        AreaType selectedAreaType = SketchPreferences.getSelectedAreaType();
        selectAreaType(selectedAreaType);
    }

    private void selectSketchTool(SketchTool toSelect) {

        SketchPreferences.setSelectedSketchTool(toSelect);
        sketchView.setSketchTool(toSelect);

        for (SketchTool sketchTool : SketchTool.values()) {

            View button = findViewById(sketchTool.getId());
            if (button == null) {
                continue; // some tools are not linked to a toolbar button
            }

            if (sketchTool == toSelect) {
                button.getBackground()
                        .setColorFilter(buttonHighlightColour, PorterDuff.Mode.SRC_ATOP);
            } else {
                button.getBackground().clearColorFilter();
            }
        }
    }

    private void selectBrushColour(BrushColour toSelect) {

        SketchPreferences.setSelectedBrushColour(toSelect);
        sketchView.setBrushColour(toSelect);

        for (BrushColour brushColour : BrushColour.values()) {

            View button = findViewById(brushColour.getId());
            if (brushColour == toSelect) {
                button.getBackground()
                        .setColorFilter(buttonHighlightColour, PorterDuff.Mode.SRC_ATOP);
                button.invalidate();
            } else {
                button.getBackground().clearColorFilter();
            }
        }
    }

    @Override
    protected void invalidateView() {
        sketchView.invalidate();
    }

    @Override
    public void onNewCrossSection(Station station) {
        sketchView.handleNewCrossSection(station);
    }

    @Override
    public boolean hasCrossSection(Station station) {
        return getSketch().getCrossSectionDetail(station) != null;
    }

    @Override
    public boolean hasRotatableCrossSection(Station station) {
        CrossSectionDetail detail = getSketch().getCrossSectionDetail(station);
        return detail != null && detail.getCrossSection().isRotatable();
    }

    @Override
    public void onNewHorizontalCrossSection(Station station) {
        sketchView.handleNewCrossSection(station, CrossSection.Orientation.HORIZONTAL);
    }

    @Override
    public void onDeleteCrossSection(Station station) {
        Sketch sketch = getSketch();
        CrossSectionDetail detail = sketch.getCrossSectionDetail(station);
        if (detail == null) {
            return;
        }
        sketch.deleteDetail(detail);
        getSurveyManager().broadcastSurveyUpdated();
        invalidateView();
    }

    @Override
    public void onRotateCrossSection(Station station) {
        sketchView.handleRotateCrossSection(station);
    }

    @Override
    public void onEditCrossSection(Station station) {
        CrossSectionDetail detail = getSketch().getCrossSectionDetail(station);
        if (detail == null) {
            return;
        }
        sketchView.launchCrossSectionEditor(detail);
    }

    @Override
    public void onRenameStation(Station station) {
        LegDialogs.renameStation(this, getSurvey(), station);
    }
}

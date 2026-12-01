package org.hwyl.sexytopo.control.activity;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import com.google.android.material.card.MaterialCardView;
import java.util.Set;
import org.hwyl.sexytopo.R;
import org.hwyl.sexytopo.control.preferences.GeneralPreferences;
import org.hwyl.sexytopo.control.preferences.LengthUnit;
import org.hwyl.sexytopo.control.survey.SurveyStats;
import org.hwyl.sexytopo.control.util.TextTools;
import org.hwyl.sexytopo.model.survey.Survey;

public class StatsActivity extends SexyTopoActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_stats);
        setupMaterialToolbar();
        applyEdgeToEdgeInsets(R.id.rootLayout, true, true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        LengthUnit unit = GeneralPreferences.getLengthUnit();
        updateLabels(unit);
        updateStats(unit);
        updateLinkedStats(unit);
    }

    private void updateStats(LengthUnit unit) {

        Survey survey = getSurvey();

        float length = SurveyStats.calcTotalLength(survey);
        setStatsField(R.id.statsFieldLength, formatLength(unit, length));
        float heightRange = SurveyStats.calcHeightRange(survey);
        setStatsField(R.id.statsFieldDepth, formatLength(unit, heightRange));
        int numberOfStations = SurveyStats.calcNumberStations(survey);
        setStatsField(R.id.statsFieldNumberStations, TextTools.formatWithComma(numberOfStations));
        int numberOfLegs = SurveyStats.calcNumberSubFullLegs(survey.getOrigin());
        setStatsField(R.id.statsFieldNumberLegs, TextTools.formatWithComma(numberOfLegs));
        int numberOfSplays = SurveyStats.calcNumberSubSplays(survey.getOrigin());
        setStatsField(R.id.statsFieldNumberSplays, TextTools.formatWithComma(numberOfSplays));
        float shortestLeg = SurveyStats.calcShortestLeg(survey);
        setStatsField(R.id.statsFieldShortestLeg, formatLength(unit, shortestLeg));
        float longestLeg = SurveyStats.calcLongestLeg(survey);
        setStatsField(R.id.statsFieldLongestLeg, formatLength(unit, longestLeg));
    }

    private void updateLinkedStats(LengthUnit unit) {

        Set<Survey> surveys = getSurvey().getRecursiveConnectedSurveys();
        surveys.add(getSurvey());

        int numberSurveys = surveys.size();

        MaterialCardView cardView = findViewById(R.id.statsAllLinkedSurveys);
        if (numberSurveys <= 1) {
            cardView.setVisibility(View.GONE);
        } else {
            cardView.setVisibility(View.VISIBLE);
        }

        float length = 0;
        float lowestHeight = Float.POSITIVE_INFINITY;
        float highestHeight = Float.NEGATIVE_INFINITY;
        int numberOfStations = 0;
        int numberOfLegs = 0;
        int numberOfSplays = 0;
        float shortestLeg = Float.POSITIVE_INFINITY;
        float longestLeg = 0;

        for (Survey survey : surveys) {
            length += SurveyStats.calcTotalLength(survey);
            float[] heightRange = SurveyStats.calcHeightRangeArray(survey);
            lowestHeight = Math.min(heightRange[0], lowestHeight);
            highestHeight = Math.max(heightRange[1], highestHeight);
            numberOfStations += SurveyStats.calcNumberStations(survey);
            numberOfLegs = SurveyStats.calcNumberSubFullLegs(survey.getOrigin());
            numberOfSplays += SurveyStats.calcNumberSubSplays(survey.getOrigin());
            longestLeg = Math.max(longestLeg, SurveyStats.calcLongestLeg(survey));
            shortestLeg = Math.min(shortestLeg, SurveyStats.calcShortestLeg(survey));
        }

        float heightRange = highestHeight - lowestHeight;
        if (Float.isInfinite(heightRange)) {
            heightRange = 0;
        }

        if (Float.isInfinite(shortestLeg)) {
            shortestLeg = 0;
        }

        setStatsField(R.id.statsFieldNumberLinkedSurveys, TextTools.formatWithComma(numberSurveys));
        setStatsField(R.id.statsFieldLinkedLength, formatLength(unit, length));
        setStatsField(R.id.statsFieldLinkedDepth, formatLength(unit, heightRange));
        setStatsField(
                R.id.statsFieldLinkedNumberStations, TextTools.formatWithComma(numberOfStations));
        setStatsField(R.id.statsFieldLinkedNumberLegs, TextTools.formatWithComma(numberOfLegs));
        setStatsField(R.id.statsFieldLinkedNumberSplays, TextTools.formatWithComma(numberOfSplays));
        setStatsField(R.id.statsFieldLinkedShortestLeg, formatLength(unit, shortestLeg));
        setStatsField(R.id.statsFieldLinkedLongestLeg, formatLength(unit, longestLeg));
    }

    private void updateLabels(LengthUnit unit) {
        setLabel(unit, R.id.statsLabelLength, R.string.stats_length);
        setLabel(unit, R.id.statsLabelDepth, R.string.stats_vertical_range);
        setLabel(unit, R.id.statsLabelLongestLeg, R.string.stats_longest_leg);
        setLabel(unit, R.id.statsLabelShortestLeg, R.string.stats_shortest_leg);
        setLabel(unit, R.id.statsLabelLinkedLength, R.string.stats_length);
        setLabel(unit, R.id.statsLabelLinkedDepth, R.string.stats_vertical_range);
        setLabel(unit, R.id.statsLabelLinkedLongestLeg, R.string.stats_longest_leg);
        setLabel(unit, R.id.statsLabelLinkedShortestLeg, R.string.stats_shortest_leg);
    }

    private void setLabel(LengthUnit unit, int id, int formatStringId) {
        setStatsField(id, unit.label(this, formatStringId));
    }

    private static String formatLength(LengthUnit unit, float metres) {
        return TextTools.formatTo2dpWithComma(unit.fromMetres(metres));
    }

    private void setStatsField(int id, String text) {
        TextView textView = findViewById(id);
        textView.setText(text);
    }
}

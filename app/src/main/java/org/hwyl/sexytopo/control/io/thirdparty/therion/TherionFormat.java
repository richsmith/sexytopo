package org.hwyl.sexytopo.control.io.thirdparty.therion;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import org.hwyl.sexytopo.control.io.thirdparty.survextherion.SurvexTherionFormat;
import org.hwyl.sexytopo.control.io.thirdparty.survextherion.SurvexTherionImporter;
import org.hwyl.sexytopo.model.geometry.ExtendedElevationDirection;
import org.hwyl.sexytopo.model.survey.Station;
import org.hwyl.sexytopo.model.survey.Survey;
import org.hwyl.sexytopo.model.survey.Trip;

/** Therion syntax, and the text of the .th file. */
public class TherionFormat extends SurvexTherionFormat {

    private static final TherionFormat INSTANCE = new TherionFormat();

    private TherionFormat() {}

    public static TherionFormat getInstance() {
        return INSTANCE;
    }

    @Override
    public char getCommentChar() {
        return '#';
    }

    @Override
    public String getCommandPrefix() {
        return "";
    }

    @Override
    public String getAnonymousStationName(boolean toWall) {
        return toWall ? "-" : ".";
    }

    @Override
    public String getExplorationDateKeyword() {
        return "explo-date ";
    }

    @Override
    public String getDatePattern() {
        return "yyyy.MM.dd";
    }

    @Override
    protected String getPassageDataStyle() {
        return "dimensions";
    }

    @Override
    public boolean canAverageRepeatedLegs() {
        return false;
    }

    @Override
    public boolean parseExploTeamLine(String effective, Map<String, List<Trip.Role>> teamMap) {
        if (!effective.startsWith("explo-team ")) {
            return false;
        }
        String name = SurvexTherionImporter.extractQuotedValue(effective, "explo-team ");
        if (!name.isEmpty()) {
            List<Trip.Role> roles = teamMap.computeIfAbsent(name, key -> new ArrayList<>());
            if (!roles.contains(Trip.Role.EXPLORATION)) {
                roles.add(Trip.Role.EXPLORATION);
            }
        }
        return true;
    }

    /** Explorers go on explo-team lines instead, so anyone who only explored is left out. */
    @Override
    protected String formatTeamLines(Trip trip) {
        StringBuilder builder = new StringBuilder();
        for (Trip.TeamEntry entry : trip.getTeam()) {
            if (!entry.hasRoles() || hasOnlyExplorerRole(entry)) {
                continue;
            }
            builder.append("team \"").append(entry.name).append("\"");
            for (Trip.Role role : entry.roles) {
                if (role != Trip.Role.EXPLORATION) {
                    builder.append(" ").append(getRoleDescription(role));
                }
            }
            builder.append("\n");
        }
        return builder.toString();
    }

    @Override
    protected String formatExploTeamLines(Trip trip) {
        StringBuilder builder = new StringBuilder();
        for (Trip.TeamEntry entry : trip.getTeam()) {
            if (entry.hasRoles() && entry.roles.contains(Trip.Role.EXPLORATION)) {
                builder.append("explo-team \"").append(entry.name).append("\"\n");
            }
        }
        return builder.toString();
    }

    private static boolean hasOnlyExplorerRole(Trip.TeamEntry entry) {
        return entry.roles.size() == 1 && entry.roles.contains(Trip.Role.EXPLORATION);
    }

    public String getEncodingText() {
        return "encoding utf-8";
    }

    public String getContent(Survey survey, List<String> th2Files, String versionInfo) {
        StringBuilder builder = new StringBuilder();

        builder.append(getEncodingText()).append("\n");
        builder.append("survey ").append(survey.getName()).append("\n");
        builder.append(getCreationComment(versionInfo)).append("\n\n");
        builder.append(getInputText(th2Files)).append("\n\n");
        builder.append(getCentrelineBlock(survey));
        builder.append("endsurvey\n");

        return builder.toString();
    }

    /** Replaces the centreline block and input statements of an existing .th file. */
    public String updateOriginalContent(
            Survey survey, String originalFileContent, List<String> th2Files) {
        String newContent = replaceCentreline(originalFileContent, getCentrelineBlock(survey));
        return replaceInputsText(newContent, getInputText(th2Files));
    }

    private String getCentrelineBlock(Survey survey) {
        return "centreline\n"
                + getCopyrightLine(survey)
                + getMetadata(survey)
                + "\n"
                + getStationCommentsData(survey)
                + getCentrelineData(survey)
                + getExtendCommands(survey)
                + "endcentreline\n";
    }

    static String getInputText(List<String> th2Files) {
        if (th2Files == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String filename : th2Files) {
            builder.append("input \"").append(filename).append("\"\n");
        }
        return builder.toString();
    }

    String getExtendCommands(Survey survey) {
        StringBuilder builder = new StringBuilder();
        Station origin = survey.getOrigin();
        builder.append("extend start ").append(origin.getName()).append("\n");

        // extend start only says where to begin; the origin's own direction is compared with the
        // default like any other station's, so a survey that starts left gets an extend left too
        walkExtendDirections(
                survey,
                ExtendedElevationDirection.DEFAULT,
                new ExtendDirectionVisitor() {
                    @Override
                    public void directionChanged(
                            Station station, ExtendedElevationDirection direction) {
                        builder.append("extend ")
                                .append(getDirectionName(direction))
                                .append(" ")
                                .append(station.getName())
                                .append("\n");
                    }

                    // Written with both of the leg's stations, so it applies to that leg alone
                    @Override
                    public void legOnly(
                            Station from, Station to, ExtendedElevationDirection direction) {
                        builder.append("extend ")
                                .append(getDirectionName(direction))
                                .append(" ")
                                .append(from.getName())
                                .append(" ")
                                .append(to.getName())
                                .append("\n");
                    }
                });

        return builder.toString();
    }

    private static String getDirectionName(ExtendedElevationDirection direction) {
        return direction.name().toLowerCase();
    }

    // The replacement text is literal, not a template: it carries free text the user typed
    // (copyright holder, licence, comments) and file names, in which a $ would otherwise be read
    // as a group reference and a backslash as an escape - throwing IllegalArgumentException and
    // aborting the export.
    static String replaceCentreline(String original, String replacementText) {
        return original.replaceFirst(
                "(?s)((centreline|centerline)(.*)(endcentreline|endcenterline)\\s*)",
                Matcher.quoteReplacement(replacementText));
    }

    static String replaceInputsText(String original, String replacementText) {
        return original.replaceFirst(
                "(?m)(^input .*\\n)+", Matcher.quoteReplacement(replacementText));
    }
}

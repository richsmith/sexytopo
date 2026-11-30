package org.hwyl.sexytopo.control.io.thirdparty.survex;

import org.hwyl.sexytopo.control.io.thirdparty.survextherion.SurvexTherionFormat;
import org.hwyl.sexytopo.model.geometry.ExtendedElevationDirection;
import org.hwyl.sexytopo.model.survey.Station;
import org.hwyl.sexytopo.model.survey.Survey;
import org.hwyl.sexytopo.model.survey.Trip;

/** Survex syntax, and the text of the .svx and .espec files. */
public class SurvexFormat extends SurvexTherionFormat {

    private static final SurvexFormat INSTANCE = new SurvexFormat();

    private SurvexFormat() {}

    public static SurvexFormat getInstance() {
        return INSTANCE;
    }

    @Override
    public char getCommentChar() {
        return ';';
    }

    @Override
    public String getCommandPrefix() {
        return "*";
    }

    @Override
    public String getAnonymousStationName(boolean toWall) {
        return toWall ? ".." : ".";
    }

    @Override
    public String getExplorationDateKeyword() {
        return "date explored ";
    }

    @Override
    public String getDatePattern() {
        return "yyyy-MM-dd";
    }

    @Override
    protected String getPassageDataStyle() {
        return "passage";
    }

    @Override
    public boolean canAverageRepeatedLegs() {
        return true;
    }

    @Override
    protected String formatTeamLines(Trip trip) {
        StringBuilder builder = new StringBuilder();
        for (Trip.TeamEntry entry : trip.getTeam()) {
            if (!entry.hasRoles()) {
                continue;
            }
            builder.append("*team \"").append(entry.name).append("\"");
            for (Trip.Role role : entry.roles) {
                builder.append(" ").append(getRoleDescription(role));
            }
            builder.append("\n");
        }
        return builder.toString();
    }

    /** Survex records explorers as a role on the team line, so there are no separate lines. */
    @Override
    protected String formatExploTeamLines(Trip trip) {
        return "";
    }

    public String getContent(Survey survey, String versionInfo) {
        StringBuilder builder = new StringBuilder();

        builder.append("*begin ").append(survey.getName()).append("\n");

        builder.append(getCreationComment(versionInfo)).append("\n");

        builder.append(getCopyrightLine(survey));
        builder.append("\n");

        builder.append(getMetadata(survey)).append("\n");
        builder.append(getStationCommentsData(survey));
        builder.append(getCentrelineData(survey));

        builder.append("*end ").append(survey.getName()).append("\n");

        return builder.toString();
    }

    /** Everything is drawn right unless told otherwise, so an .espec is only needed if not. */
    public boolean hasNonDefaultDirections(Survey survey) {
        return survey.getAllStations().stream()
                .anyMatch(
                        station ->
                                station.getExtendedElevationDirection()
                                        != ExtendedElevationDirection.DEFAULT);
    }

    public String getEspecContent(Survey survey) {
        StringBuilder builder = new StringBuilder();

        // *start only says where to begin; the origin's own direction is compared with the
        // default like any other station's, so a survey that starts left gets an *eleft too
        builder.append(SurvexConstants.ESPEC_START)
                .append(" ")
                .append(survey.getOrigin().getName())
                .append("\n");

        walkExtendDirections(
                survey,
                ExtendedElevationDirection.DEFAULT,
                new ExtendDirectionVisitor() {
                    @Override
                    public void directionChanged(
                            Station station, ExtendedElevationDirection direction) {
                        String command =
                                direction == ExtendedElevationDirection.LEFT
                                        ? SurvexConstants.ESPEC_LEFT
                                        : SurvexConstants.ESPEC_RIGHT;
                        builder.append(command).append(" ").append(station.getName()).append("\n");
                    }

                    // The two-station form isn't supported by Survex's extend tool in .espec
                    // files, so it's written as a comment to keep the information without
                    // breaking the file.
                    @Override
                    public void legOnly(
                            Station from, Station to, ExtendedElevationDirection direction) {
                        builder.append(SurvexConstants.ESPEC_COMMENT_PREFIX)
                                .append(SurvexConstants.ESPEC_VERTICAL)
                                .append(" ")
                                .append(from.getName())
                                .append(" ")
                                .append(to.getName())
                                .append("\n");
                    }
                });

        return builder.toString();
    }
}

package org.hwyl.sexytopo.control.io.thirdparty.survextherion;

import android.annotation.SuppressLint;
import android.content.Context;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.hwyl.sexytopo.SexyTopoConstants;
import org.hwyl.sexytopo.control.activity.SexyTopoActivity;
import org.hwyl.sexytopo.control.survey.GraphToListTranslator;
import org.hwyl.sexytopo.control.util.TextTools;
import org.hwyl.sexytopo.model.geometry.ExtendedElevationDirection;
import org.hwyl.sexytopo.model.survey.Leg;
import org.hwyl.sexytopo.model.survey.LegFilter;
import org.hwyl.sexytopo.model.survey.Station;
import org.hwyl.sexytopo.model.survey.Survey;
import org.hwyl.sexytopo.model.survey.Trip;
import org.hwyl.sexytopo.model.table.TableCol;

/**
 * The text syntax Survex and Therion have in common: centreline data, trip metadata, station
 * comments and copyright. Subclasses supply the details that differ between the two, such as the
 * comment character and whether commands take a leading "*".
 */
public abstract class SurvexTherionFormat {

    public abstract char getCommentChar();

    /** The prefix every command takes: "*" for Survex, nothing for Therion. */
    public abstract String getCommandPrefix();

    /**
     * Name of the anonymous station at the end of a splay. To a wall: Survex ".." Therion "-". To
     * another feature: "." in both.
     */
    public abstract String getAnonymousStationName(boolean toWall);

    /** Exploration date keyword: "date explored " for Survex, "explo-date " for Therion. */
    public abstract String getExplorationDateKeyword();

    /**
     * Export date pattern: Survex uses ISO 8601 (supported since Survex 1.4.13); Therion only
     * accepts dots, as it reads "-" as a date range.
     */
    public abstract String getDatePattern();

    /** The data style holding station comments: "passage" for Survex, "dimensions" for Therion. */
    protected abstract String getPassageDataStyle();

    /**
     * Whether this format can average repeated readings between the same pair of stations itself,
     * so promoted legs can be exported as their raw readings. Survex can (its least-squares
     * adjustment averages parallel legs); Therion can't yet (therion/therion#729).
     */
    public abstract boolean canAverageRepeatedLegs();

    /** The team lines that go with the survey date. */
    protected abstract String formatTeamLines(Trip trip);

    /** The team lines that go with the exploration date; only Therion has any. */
    protected abstract String formatExploTeamLines(Trip trip);

    /**
     * Try to parse a team-related line during import. Returns true if the line was consumed (e.g.
     * explo-team in Therion).
     */
    public boolean parseExploTeamLine(String effective, Map<String, List<Trip.Role>> teamMap) {
        return false;
    }

    /** "*data passage" for Survex, "data dimensions" for Therion. */
    public String getDataPassagePrefix() {
        return getCommandPrefix() + "data " + getPassageDataStyle();
    }

    /** ";*instrument insts " for Survex, "#instrument insts " for Therion. */
    public String getCommentedInstrumentPrefix() {
        return getCommentChar() + getCommandPrefix() + "instrument insts ";
    }

    /** Strips the command prefix from a line, if it has one. */
    public String stripCommandPrefix(String line) {
        String prefix = getCommandPrefix();
        if (!prefix.isEmpty() && line.startsWith(prefix)) {
            return line.substring(prefix.length());
        }
        return line;
    }

    /**
     * The app name and version, as written in the creation comment. Import reads the version back
     * to tell which conventions the file was written with.
     */
    public static String getVersionInfo(Context context) {
        return SexyTopoConstants.APP_NAME + " " + SexyTopoActivity.getVersionName(context);
    }

    @SuppressLint("SimpleDateFormat")
    public String getCreationComment(String versionInfo) {
        String dateOnly = new SimpleDateFormat("yyyy-MM-dd").format(new Date());
        return getCommentChar() + " Created with " + versionInfo + " on " + dateOnly;
    }

    public String getMetadata(Survey survey) {
        Trip trip = survey.getTrip();
        if (trip == null) {
            return "";
        }

        StringBuilder builder = new StringBuilder();
        String prefix = getCommandPrefix();
        char commentChar = getCommentChar();
        String exploDateKeyword = getExplorationDateKeyword();

        builder.append(prefix)
                .append("date ")
                .append(formatDate(trip.getSurveyDate()))
                .append("\n");

        // Instrument line - commented ONLY if field is empty
        if (trip.hasInstrument()) {
            builder.append(prefix)
                    .append("instrument insts \"")
                    .append(trip.getInstrument())
                    .append("\"\n");
        } else {
            builder.append(getCommentedInstrumentPrefix()).append("\"\"\n");
        }

        builder.append(formatTeamLines(trip));

        // Blank line before explo block
        builder.append("\n");

        // Explo-date: three cases:
        //   1. Linked to survey date -> use survey date
        //   2. Unlinked and date set -> use the explicit exploration date
        //   3. Unlinked and date empty -> commented-out placeholder (like blank instrument)
        Date exploDate =
                trip.isExplorationDateLinked() ? trip.getSurveyDate() : trip.getExplorationDate();
        if (exploDate != null) {
            builder.append(prefix)
                    .append(exploDateKeyword)
                    .append(formatDate(exploDate))
                    .append("\n");
        } else {
            builder.append(commentChar).append(prefix).append(exploDateKeyword).append("\n");
        }

        builder.append(formatExploTeamLines(trip));

        if (trip.getComments() != null && !trip.getComments().isEmpty()) {
            builder.append("\n");
            builder.append(commentChar).append("Comment from SexyTopo trip information\n");
            for (String line : trip.getComments().split("\n")) {
                builder.append(commentChar).append(line).append("\n");
            }
        }

        return builder.toString();
    }

    /**
     * Returns the copyright line for the survey's trip - *copyright {year} "{holder}" ;"{licence}"
     * for Survex, or the same without the leading * and with # as the comment character for
     * Therion. Returns "" if there's no trip, or the trip has neither a copyright holder nor a
     * licence set.
     *
     * <p>The holder is always quoted, and is rendered as an empty pair of quotes if blank. The
     * licence (also quoted) is only appended, as a trailing comment, if it is set; if there's no
     * licence, the line ends after the holder.
     */
    public String getCopyrightLine(Survey survey) {
        Trip trip = survey.getTrip();
        if (trip == null || (!trip.hasCopyrightHolder() && !trip.hasLicence())) {
            return "";
        }

        String holder = trip.hasCopyrightHolder() ? trip.getCopyrightHolder() : "";

        // The year is normally always present, since a trip is created with today's date, but
        // an imported survey can leave it unset; omit it rather than writing an empty slot.
        String year = TextTools.formatYear(trip.getSurveyDate());

        StringBuilder builder = new StringBuilder();
        builder.append(getCommandPrefix()).append("copyright ");
        if (!year.isEmpty()) {
            builder.append(year).append(" ");
        }
        builder.append("\"").append(holder).append("\"");

        if (trip.hasLicence()) {
            builder.append(" ")
                    .append(getCommentChar())
                    .append("\"")
                    .append(trip.getLicence())
                    .append("\"");
        }

        builder.append("\n");
        return builder.toString();
    }

    public String getStationCommentsData(Survey survey) {
        List<Station> stationsWithComments = new ArrayList<>();
        collectStationsWithComments(survey.getOrigin(), stationsWithComments);

        if (stationsWithComments.isEmpty()) {
            return "";
        }

        StringBuilder builder = new StringBuilder();
        builder.append(getDataPassagePrefix()).append(" station left right up down ignoreall\n");

        for (Station station : stationsWithComments) {
            builder.append(station.getName()).append("\t");
            // LRUD placeholders are unused for now, required by the format
            builder.append("-\t-\t-\t-\t");
            builder.append(flattenComment(station.getComment()));
            builder.append("\n");
        }

        builder.append("\n");

        return builder.toString();
    }

    private static void collectStationsWithComments(Station station, List<Station> result) {
        if (station.hasComment()) {
            result.add(station);
        }
        for (Leg leg : station.getOnwardLegs(LegFilter.LEGS)) {
            collectStationsWithComments(leg.getDestination(), result);
        }
    }

    public String getCentrelineData(Survey survey) {
        StringBuilder builder = new StringBuilder();
        builder.append(getCommandPrefix())
                .append("data normal from to tape compass clino ignoreall\n");

        List<GraphToListTranslator.SurveyListEntry> list =
                new GraphToListTranslator()
                        .toChronoListOfSurveyListEntries(
                                survey, LegFilter.ALL.includeDisabled(true));

        for (GraphToListTranslator.SurveyListEntry entry : list) {
            formatEntry(builder, entry);
            builder.append("\n");
        }

        // Blank line after data block
        builder.append("\n");

        return builder.toString();
    }

    private void formatEntry(StringBuilder builder, GraphToListTranslator.SurveyListEntry entry) {

        GraphToListTranslator.AsTakenReading reading =
                GraphToListTranslator.toAsTakenReading(entry);
        String fromName = reading.getFrom().getName();
        Leg leg = reading.getLeg();
        Station to = reading.getTo();
        String toName = to.getName();

        // A splay's anonymous station is written in the format's own notation. Test the station,
        // not the leg: the as-taken reading of a backward leg has no destination.
        if (to.isAnonymous()) {
            toName = getAnonymousStationName(to == Station.ANONYMOUS_WALL);
        }

        if (leg.wasPromoted() && canAverageRepeatedLegs()) {
            formatRepeatedReadingsForAveraging(builder, fromName, toName, leg);
            return;
        }

        // Disabled splays are commented out.
        if (!leg.isEnabled()) {
            builder.append(getCommentChar());
        }
        formatDataLine(builder, fromName, toName, leg, leg.getComment());

        // Formats that can't average repeated legs get the averaged reading, followed by the raw
        // readings as comments for reference
        if (leg.wasPromoted()) {
            for (Leg precursor : leg.getPromotedFrom()) {
                builder.append("\n").append(getCommentChar());
                formatDataLine(builder, fromName, toName, precursor, precursor.getComment());
            }
        }
    }

    /**
     * Writes a promoted leg's raw readings as separate data lines, with no averaged line, for the
     * format to average itself. The leg's comment goes on the first line, joined with the first
     * reading's own comment if it has one.
     */
    private static void formatRepeatedReadingsForAveraging(
            StringBuilder builder, String fromName, String toName, Leg leg) {

        Leg[] precursors = leg.getPromotedFrom();
        for (int i = 0; i < precursors.length; i++) {
            if (i > 0) {
                builder.append("\n");
            }
            Leg precursor = precursors[i];
            String trailingComment =
                    (i == 0)
                            ? combineComments(leg.getComment(), precursor.getComment())
                            : precursor.getComment();
            formatDataLine(builder, fromName, toName, precursor, trailingComment);
        }
    }

    /** Writes one from/to/tape/compass/clino data line, with an optional trailing comment. */
    private static void formatDataLine(
            StringBuilder builder,
            String fromName,
            String toName,
            Leg leg,
            String trailingComment) {

        formatField(builder, fromName);
        formatField(builder, toName);
        formatField(builder, TableCol.DISTANCE.format(leg.getDistance(), Locale.UK));
        formatField(builder, TableCol.AZIMUTH.format(leg.getAzimuth(), Locale.UK));
        formatField(builder, String.format(Locale.UK, "%.2f", leg.getInclination()));

        if (trailingComment != null && !trailingComment.isEmpty()) {
            builder.append(flattenComment(trailingComment));
        }
    }

    private static void formatField(StringBuilder builder, String value) {
        builder.append(value).append("\t");
    }

    /** Joins two optional comments with " :: " if both are set, else returns whichever is. */
    private static String combineComments(String primary, String secondary) {
        boolean hasPrimary = primary != null && !primary.isEmpty();
        boolean hasSecondary = secondary != null && !secondary.isEmpty();
        if (hasPrimary && hasSecondary) {
            return primary + " :: " + secondary;
        }
        return hasPrimary ? primary : (hasSecondary ? secondary : "");
    }

    /** Writes line breaks as a literal \n, so the comment stays on one line. */
    private static String flattenComment(String comment) {
        return comment.replaceAll("(\\r|\\n|\\r\\n)+", "\\\\n");
    }

    @SuppressLint("SimpleDateFormat")
    private String formatDate(Date date) {
        return new SimpleDateFormat(getDatePattern()).format(date);
    }

    protected static String getRoleDescription(Trip.Role role) {
        switch (role) {
            case BOOK:
                return "notes";
            case INSTRUMENTS:
                return "instruments";
            case EXPLORATION:
                return "explorer";
            case DOG:
            default:
                return "assistant";
        }
    }

    /** Receives the extended elevation directions found by walkExtendDirections. */
    protected interface ExtendDirectionVisitor {

        /** The direction changes at this station and carries on down the survey from it. */
        void directionChanged(Station station, ExtendedElevationDirection direction);

        /** A direction that applies to the leg between these two stations alone. */
        void legOnly(Station from, Station to, ExtendedElevationDirection direction);
    }

    /**
     * Walks the survey from the origin, reporting each place the extended elevation direction
     * changes from the one the station inherits. The origin is compared with initialDirection.
     */
    protected static void walkExtendDirections(
            Survey survey,
            ExtendedElevationDirection initialDirection,
            ExtendDirectionVisitor visitor) {
        walkExtendDirections(survey.getOrigin(), null, initialDirection, visitor);
    }

    private static void walkExtendDirections(
            Station station,
            Station fromStation,
            ExtendedElevationDirection inheritedDirection,
            ExtendDirectionVisitor visitor) {

        ExtendedElevationDirection direction = station.getExtendedElevationDirection();

        // A direction that doesn't propagate applies to this leg alone, so it doesn't change the
        // direction the rest of the survey inherits.
        ExtendedElevationDirection onwardDirection;
        if (!direction.propagates()) {
            visitor.legOnly(fromStation, station, direction);
            onwardDirection = inheritedDirection;
        } else {
            if (direction != inheritedDirection) {
                visitor.directionChanged(station, direction);
            }
            onwardDirection = direction;
        }

        for (Leg leg : station.getOnwardLegs(LegFilter.LEGS)) {
            walkExtendDirections(leg.getDestination(), station, onwardDirection, visitor);
        }
    }
}

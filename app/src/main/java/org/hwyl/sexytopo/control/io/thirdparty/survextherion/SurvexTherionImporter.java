package org.hwyl.sexytopo.control.io.thirdparty.survextherion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hwyl.sexytopo.control.Log;
import org.hwyl.sexytopo.control.survey.SurveyUpdater;
import org.hwyl.sexytopo.model.survey.Leg;
import org.hwyl.sexytopo.model.survey.Station;
import org.hwyl.sexytopo.model.survey.Survey;
import org.hwyl.sexytopo.model.survey.Trip;

/** Shared importer for Survex and Therion data. */
public class SurvexTherionImporter {

    public static final Pattern COMMENT_INSTRUCTION_REGEX = Pattern.compile("([{].*?[}])");

    /**
     * Matches a copyright/licence line as produced by SurvexTherionFormat.getCopyrightLine:
     * copyright {year} "{holder}" [;#]"{licence}", where the trailing comment-char/licence portion
     * is optional. Group 1 is the copyright holder, group 2 is the licence (null if no licence was
     * present).
     */
    private static final Pattern COPYRIGHT_LINE_REGEX =
            Pattern.compile("copyright\\s+\\S+\\s+\"([^\"]*)\"(?:\\s*[;#]\"([^\"]*)\")?");

    /**
     * Parse centreline data from Survex/Therion format.
     *
     * <p>Handles: - Forward and backward legs (detects based on station order) - Promoted legs in
     * inline{} format: {from: d1 a1 i1, d2 a2 i2, ...} - Promoted legs in commented new lines
     * format (below main leg) - Promoted legs written as consecutive repeated lines between the
     * same station pair (averaged on import) - Commented-out splays, which are imported as disabled
     * splays - Both Survex (;) and Therion (#) comment styles
     *
     * @param text The centreline data text
     * @param survey The survey to populate
     * @throws Exception if parsing fails
     */
    public static void parseCentreline(String text, Survey survey) throws Exception {
        parseCentreline(text, survey, false);
    }

    /**
     * Parse centreline data, with control over where trailing leg-line comments are applied.
     *
     * <p>When {@code useLegComments} is {@code true} (files written by SexyTopo 1.11.3+, or files
     * with no SexyTopo version header), a trailing comment on a data line is stored on the {@link
     * Leg} itself. Promoted-leg precursor comments are similarly stored on each precursor {@link
     * Leg}.
     *
     * <p>When {@code useLegComments} is {@code false} (files written by SexyTopo 1.11.2 or
     * earlier), the legacy behaviour applies: the comment is stored on the newer station of the
     * leg.
     *
     * @param text The centreline data text
     * @param survey The survey to populate
     * @param useLegComments {@code true} to attach comments to legs/splays; {@code false} for the
     *     legacy station-comment path
     * @throws Exception if parsing fails
     */
    public static void parseCentreline(String text, Survey survey, boolean useLegComments)
            throws Exception {

        Map<String, Station> nameToStation = new HashMap<>();

        String[] lines = text.split("\n");
        for (int lineIndex = 0; lineIndex < lines.length; lineIndex++) {
            String line = lines[lineIndex];

            String trimmed = line.trim();
            if (trimmed.equals("") || trimmed.startsWith("*")) {
                continue;
            }

            // Pure comment lines are skipped, apart from commented-out splays, which are disabled
            // splays. (Commented-out promoted leg readings are picked up with their leg below.)
            if (trimmed.startsWith(";") || trimmed.startsWith("#")) {
                ParsedLegLine disabledSplay = parseDisabledSplayLine(trimmed);
                if (disabledSplay != null) {
                    addLegToSurvey(
                            survey,
                            nameToStation,
                            disabledSplay.fromName,
                            disabledSplay.toName,
                            disabledSplay.distance,
                            disabledSplay.azimuth,
                            disabledSplay.inclination,
                            disabledSplay.comment,
                            new ArrayList<>(),
                            useLegComments,
                            false);
                }
                continue;
            }

            try {
                ParsedLegLine current = parseLegLine(trimmed);
                if (current == null) {
                    continue; // fewer than 5 tokens - not a valid leg line
                }

                boolean isSplay = getAnonymousStationForToken(current.toName) != null;

                // Splays are never grouped - each is its own independent reading, even when
                // several share the same anonymous-station token as their "to".
                if (!isSplay) {
                    List<ParsedLegLine> repeatGroup =
                            collectRepeatedRealLines(lines, lineIndex, current);
                    if (repeatGroup.size() > 1) {
                        addAveragedLegGroupToSurvey(
                                survey, nameToStation, repeatGroup, useLegComments);
                        lineIndex += repeatGroup.size() - 1;
                        continue;
                    }
                }

                // Check for commented new lines promoted legs in subsequent lines
                List<Leg> commentedNewLineLegs =
                        parseCommentedNewLinePromotedLegs(
                                lines, lineIndex, current.fromName, current.toName, useLegComments);

                addLegToSurvey(
                        survey,
                        nameToStation,
                        current.fromName,
                        current.toName,
                        current.distance,
                        current.azimuth,
                        current.inclination,
                        current.comment,
                        commentedNewLineLegs,
                        useLegComments,
                        true);

            } catch (Exception exception) {
                throw new Exception("Error importing this line: " + line);
            }
        }
    }

    /**
     * Parse passage data section to extract station comments.
     *
     * <p>Supports:
     *
     * <ul>
     *   <li>Therion: "data dimensions station left right up down ignoreall"
     *   <li>Survex: "*data passage station left right up down ignoreall"
     * </ul>
     *
     * @param text The full file text (may contain multiple sections)
     * @param format the file format being parsed (SURVEX or THERION)
     * @return Map of station name to passage comment
     */
    public static Map<String, String> parsePassageData(String text, SurvexTherionFormat format) {
        String dataPassagePrefix = format.getDataPassagePrefix();
        String dataCommandPrefix = format.getCommandPrefix() + "data ";
        Map<String, String> passageComments = new HashMap<>();

        String[] lines = text.split("\n");
        boolean inPassageBlock = false;

        for (String line : lines) {
            String trimmed = line.trim();

            if (trimmed.isEmpty()) {
                continue;
            }

            if (trimmed.startsWith(dataPassagePrefix)) {
                inPassageBlock = true;
                continue;
            }

            // Exit passage block on any other data command
            if (inPassageBlock
                    && trimmed.startsWith(dataCommandPrefix)
                    && !trimmed.startsWith(dataPassagePrefix)) {
                inPassageBlock = false;
                continue;
            }

            // If in passage block, parse station and comment
            if (inPassageBlock) {
                // Skip comment lines and command lines
                if (trimmed.startsWith(";")
                        || trimmed.startsWith("#")
                        || trimmed.startsWith("*")
                        || trimmed.startsWith("extend")) {
                    continue;
                }

                // Parse: <station> <comment text>
                // Station name is first token, rest is comment
                String[] parts = trimmed.split("\\s+", 2);
                if (parts.length == 2) {
                    String stationName = parts[0];
                    String comment = parts[1].trim();
                    passageComments.put(stationName, comment);
                }
            }
        }

        return passageComments;
    }

    /**
     * Merge passage data comments with existing station comments.
     *
     * <p>If a station has both a passage comment and a leg-line comment,
     *
     * <p>Format: {passage comment} :: {leg-line comment}
     *
     * @param survey The survey with stations
     * @param passageComments Map of station name to passage comment
     */
    public static void mergePassageComments(Survey survey, Map<String, String> passageComments) {
        for (Map.Entry<String, String> entry : passageComments.entrySet()) {
            String stationName = entry.getKey();
            String passageComment = entry.getValue();

            try {
                Station station = survey.getStationByName(stationName);
                if (station != null) {
                    String existingComment = station.getComment();

                    if (existingComment == null || existingComment.trim().isEmpty()) {
                        // No existing comment, just use passage comment
                        station.setComment(passageComment);
                    } else {
                        // Both exist, combine with " :: " separator
                        // Format: passage comment :: leg-line comment
                        String combinedComment = passageComment + " :: " + existingComment;
                        station.setComment(combinedComment);
                    }
                }
            } catch (Exception e) {
                Log.e("Failed to merge passage comment for station " + stationName + ": " + e);
            }
        }
    }

    public static Trip parseMetadata(String text, SurvexTherionFormat format) {
        char commentChar = format.getCommentChar();

        Date surveyDate = null;
        Date explorationDate = null; // explo-date / date explored line
        String instrument = null;
        String copyrightHolder = null;
        String licence = null;
        Map<String, List<Trip.Role>> teamMap = new java.util.LinkedHashMap<>();
        StringBuilder tripComments = new StringBuilder();
        boolean foundAnyMetadata = false;
        boolean readingTripComments = false;

        String[] lines = text.split("\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                readingTripComments = false;
                continue;
            }

            // Strip command prefix for uniform data handling
            String effective = format.stripCommandPrefix(trimmed);

            // Survey date (but not "date explored")
            if (effective.startsWith("date ") && !effective.startsWith("date explored")) {
                String dateStr = effective.substring(5).trim();
                surveyDate = parseDate(dateStr);
                if (surveyDate != null) foundAnyMetadata = true;
                continue;
            }

            // Instrument: "instrument insts \"name\""
            // Commented out instrument are ignored
            if (effective.startsWith("instrument insts ")) {
                instrument = extractQuotedValue(effective, "instrument insts ");
                foundAnyMetadata = true;
                continue;
            }
            // Commented-out instrument line — explicitly clear
            if (trimmed.startsWith(format.getCommentedInstrumentPrefix())) {
                instrument = null;
                foundAnyMetadata = true;
                continue;
            }

            // Copyright / licence: "copyright <year> \"<holder>\" [;#]\"<licence>\""
            if (effective.startsWith("copyright ")) {
                Matcher copyrightMatcher = COPYRIGHT_LINE_REGEX.matcher(effective);
                if (copyrightMatcher.find()) {
                    String holderText = copyrightMatcher.group(1);
                    if (holderText != null && !holderText.isEmpty()) {
                        copyrightHolder = holderText;
                    }
                    String licenceText = copyrightMatcher.group(2);
                    if (licenceText != null && !licenceText.isEmpty()) {
                        licence = licenceText;
                    }
                }
                foundAnyMetadata = true;
                continue;
            }

            // Team: "team \"Name\" role1 role2"
            if (effective.startsWith("team ")) {
                parseTeamLine(effective, teamMap);
                foundAnyMetadata = true;
                continue;
            }

            // Exploration date
            String exploDateKeyword = format.getExplorationDateKeyword();
            if (effective.startsWith(exploDateKeyword)) {
                String dateStr = effective.substring(exploDateKeyword.length()).trim();
                explorationDate = parseDate(dateStr);
                foundAnyMetadata = true;
                continue;
            }
            // Commented exploration date placeholder
            String commentedExploDate = commentChar + format.getCommandPrefix() + exploDateKeyword;
            if (trimmed.startsWith(commentedExploDate)) {
                foundAnyMetadata = true;
                continue;
            }

            // Explo-team (Therion only) / format-specific team parsing
            if (format.parseExploTeamLine(effective, teamMap)) {
                foundAnyMetadata = true;
                continue;
            }

            // Trip comments block: "#Comment from SexyTopo trip information"
            String commentPrefix = String.valueOf(commentChar);
            if (trimmed.startsWith(commentPrefix + "Comment from SexyTopo trip information")) {
                readingTripComments = true;
                continue;
            }
            if (readingTripComments && trimmed.startsWith(commentPrefix)) {
                if (tripComments.length() > 0) tripComments.append("\n");
                tripComments.append(trimmed.substring(1));
                continue;
            }

            readingTripComments = false;
        }

        if (!foundAnyMetadata) {
            return null;
        }

        Trip trip = new Trip();

        if (surveyDate != null) {
            trip.setSurveyDate(surveyDate);
        }
        if (explorationDate != null) {
            trip.setExplorationDate(explorationDate);
            trip.setExplorationDateLinked(false);
        } else {
            trip.setExplorationDateLinked(true);
        }

        trip.setInstrument(instrument);

        if (copyrightHolder != null) {
            trip.setCopyrightHolder(copyrightHolder);
        }
        if (licence != null) {
            trip.setLicence(licence);
        }

        // Build team list
        List<Trip.TeamEntry> teamEntries = new ArrayList<>();
        for (Map.Entry<String, List<Trip.Role>> entry : teamMap.entrySet()) {
            teamEntries.add(new Trip.TeamEntry(entry.getKey(), entry.getValue()));
        }
        trip.setTeam(teamEntries);

        if (tripComments.length() > 0) {
            trip.setComments(tripComments.toString());
        }

        return trip;
    }

    private static void parseTeamLine(String line, Map<String, List<Trip.Role>> teamMap) {
        // line: team "Name" role1 role2
        String afterTeam = line.substring(5).trim();
        String name = null;
        String rolesStr = "";

        if (afterTeam.startsWith("\"")) {
            int closeQuote = afterTeam.indexOf('"', 1);
            if (closeQuote > 0) {
                name = afterTeam.substring(1, closeQuote);
                rolesStr = afterTeam.substring(closeQuote + 1).trim();
            }
        }

        if (name == null || name.isEmpty()) return;

        List<Trip.Role> roles = teamMap.get(name);
        if (roles == null) {
            roles = new ArrayList<>();
            teamMap.put(name, roles);
        }

        if (!rolesStr.isEmpty()) {
            for (String roleStr : rolesStr.split("\\s+")) {
                Trip.Role role = parseRole(roleStr);
                if (role != null && !roles.contains(role)) {
                    roles.add(role);
                }
            }
        }
    }

    private static Trip.Role parseRole(String roleStr) {
        switch (roleStr.toLowerCase()) {
            case "notes":
                return Trip.Role.BOOK;
            case "instruments":
                return Trip.Role.INSTRUMENTS;
            case "explorer":
                return Trip.Role.EXPLORATION;
            case "dog":
            case "assistant":
                return Trip.Role.DOG;
            default:
                return null;
        }
    }

    public static String extractQuotedValue(String line, String prefix) {
        String rest = line.substring(prefix.length()).trim();
        if (rest.startsWith("\"") && rest.endsWith("\"")) {
            return rest.substring(1, rest.length() - 1);
        }
        return rest;
    }

    /**
     * A year-month-day date, separated by ".", "/" or "-" (the same one throughout). What may
     * follow is a range ("-" or whitespace then the end date) or a Therion "@time", which are
     * ignored, since a trip holds a single day.
     */
    private static final Pattern DATE_REGEX =
            Pattern.compile("^(\\d{4})([./-])(\\d{1,2})\\2(\\d{1,2})(?=$|[\\s@-])");

    /** Returns null for partial or impossible dates, rather than guessing a day. */
    static Date parseDate(String dateStr) {
        Matcher matcher = DATE_REGEX.matcher(dateStr);
        if (matcher.find()) {
            Calendar calendar = Calendar.getInstance();
            calendar.clear();
            calendar.setLenient(false);
            calendar.set(
                    Integer.parseInt(matcher.group(1)),
                    Integer.parseInt(matcher.group(3)) - 1,
                    Integer.parseInt(matcher.group(4)));
            try {
                return calendar.getTime();
            } catch (IllegalArgumentException ignored) {
                // Impossible date such as 2026.13.40; fall through and log it.
            }
        }
        Log.e("Failed to parse date: " + dateStr);
        return null;
    }

    /**
     * The anonymous station a splay token stands for, or null if the name is a real station.
     *
     * <p>Therion uses "-" for a wall and "." for another feature. Survex uses ".." for a wall and
     * "." for another feature; its "..." is a point with no implied type, which is read as another
     * feature, so it comes back as "." on export. See the "Anonymous stations" section of the
     * Survex manual.
     *
     * <p>A hand-written or third-party file may use any of these, so all are accepted whichever
     * format is being imported.
     */
    private static Station getAnonymousStationForToken(String token) {
        switch (token) {
            case "-":
            case "..":
                return Station.ANONYMOUS_WALL;
            case ".":
            case "...":
                return Station.ANONYMOUS_FEATURE;
            default:
                return null;
        }
    }

    /** A single leg line's fields, parsed but not yet added to the survey. */
    private static final class ParsedLegLine {
        final String fromName;
        final String toName;
        final float distance;
        final float azimuth;
        final float inclination;
        final String comment;

        ParsedLegLine(
                String fromName,
                String toName,
                float distance,
                float azimuth,
                float inclination,
                String comment) {
            this.fromName = fromName;
            this.toName = toName;
            this.distance = distance;
            this.azimuth = azimuth;
            this.inclination = inclination;
            this.comment = comment;
        }
    }

    /**
     * Parses a trimmed line's leading five fields (from, to, tape, compass, clino) and any trailing
     * comment. Returns null if the line doesn't have at least five whitespace-separated tokens, so
     * isn't a valid leg line.
     *
     * <p>Any tokens after the five fields form the comment tail, which may optionally start with a
     * comment character (# or ;) that is stripped - both "1 2 3.0 45.0 0.0 # My Chamber" and "1 2
     * 3.0 45.0 0.0 My Chamber" are valid and produce the same comment.
     */
    private static ParsedLegLine parseLegLine(String trimmedLine) {
        String[] allTokens = trimmedLine.split("\\s+");
        if (allTokens.length < 5) {
            return null;
        }

        String fromName = allTokens[0];
        String toName = allTokens[1];
        float distance = Float.parseFloat(allTokens[2]);
        float azimuth = Float.parseFloat(allTokens[3]);
        float inclination = Float.parseFloat(allTokens[4]);

        String comment = "";
        if (allTokens.length > 5) {
            String tail = String.join(" ", Arrays.copyOfRange(allTokens, 5, allTokens.length));
            if (tail.startsWith(";") || tail.startsWith("#")) {
                tail = tail.substring(1).trim();
            }
            comment = tail;
        }

        return new ParsedLegLine(fromName, toName, distance, azimuth, inclination, comment);
    }

    /**
     * Parses a commented-out line as a disabled splay, which is how disabled splays are exported.
     * Returns null if the line isn't one. Comments are common, so this is deliberately strict: the
     * line must be a splay data line, from a real station, with valid readings.
     */
    private static ParsedLegLine parseDisabledSplayLine(String commentedLine) {
        try {
            ParsedLegLine parsed = parseLegLine(commentedLine.substring(1).trim());
            if (parsed == null
                    || getAnonymousStationForToken(parsed.fromName) != null
                    || getAnonymousStationForToken(parsed.toName) == null) {
                return null;
            }
            // Rejects readings that are out of range
            new Leg(parsed.distance, parsed.azimuth, parsed.inclination);
            return parsed;
        } catch (IllegalArgumentException exception) {
            // Not a splay line - includes NumberFormatException, which is a kind of this
            return null;
        }
    }

    /**
     * Collects the run of consecutive data lines, starting at first, that share its from/to station
     * pair. This is how repeated readings of one leg are written for Survex, which averages them
     * itself. Callers shouldn't pass splays, which are never grouped.
     *
     * <p>The run stops at a blank, comment or command line, or at any line that doesn't parse; an
     * unparseable line is left for the main loop to report against the right line.
     */
    private static List<ParsedLegLine> collectRepeatedRealLines(
            String[] lines, int startIndex, ParsedLegLine first) {

        List<ParsedLegLine> group = new ArrayList<>();
        group.add(first);

        for (int i = startIndex + 1; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            if (trimmed.isEmpty()
                    || trimmed.startsWith("*")
                    || trimmed.startsWith(";")
                    || trimmed.startsWith("#")) {
                break;
            }

            ParsedLegLine candidate;
            try {
                candidate = parseLegLine(trimmed);
            } catch (NumberFormatException exception) {
                break;
            }
            if (candidate == null
                    || !candidate.fromName.equals(first.fromName)
                    || !candidate.toName.equals(first.toName)) {
                break;
            }

            group.add(candidate);
        }

        return group;
    }

    /**
     * Adds one leg averaged from repeated readings (using the selected leg amalgamation algorithm,
     * as for a live survey), keeping the raw readings as its promotedFrom.
     *
     * <p>The first line's trailing comment becomes the leg's comment; any later line's comment
     * stays on that raw reading.
     */
    private static void addAveragedLegGroupToSurvey(
            Survey survey,
            Map<String, Station> nameToStation,
            List<ParsedLegLine> group,
            boolean useLegComments) {

        List<Leg> rawLegs = new ArrayList<>();
        for (int i = 0; i < group.size(); i++) {
            ParsedLegLine parsedLine = group.get(i);
            Leg rawLeg = new Leg(parsedLine.distance, parsedLine.azimuth, parsedLine.inclination);
            if (useLegComments && i > 0 && !parsedLine.comment.isEmpty()) {
                rawLeg.setComment(parsedLine.comment);
            }
            rawLegs.add(rawLeg);
        }

        Leg averaged = SurveyUpdater.averageLegs(rawLegs);
        ParsedLegLine first = group.get(0);

        addLegToSurvey(
                survey,
                nameToStation,
                first.fromName,
                first.toName,
                averaged.getDistance(),
                averaged.getAzimuth(),
                averaged.getInclination(),
                first.comment,
                rawLegs,
                useLegComments,
                true);
    }

    private static void addLegToSurvey(
            Survey survey,
            Map<String, Station> nameToStation,
            String fromName,
            String toName,
            float distance,
            float azimuth,
            float inclination,
            String comment,
            List<Leg> rawPromotedLegCandidates,
            boolean useLegComments,
            boolean enabled) {

        Station anonymousStation = getAnonymousStationForToken(toName);
        boolean isSplay = anonymousStation != null;

        // Detect if this is a backward leg BEFORE creating new stations
        boolean isBackward = isBackwardLeg(fromName, toName, nameToStation);

        Station from = nameToStation.get(fromName);
        if (from == null) {
            from = new Station(fromName);
            nameToStation.put(fromName, from);
        }

        Station to = anonymousStation;
        if (!isSplay) {
            to = nameToStation.get(toName);
            if (to == null) {
                to = new Station(toName);
                nameToStation.put(toName, to);
            }
        }

        // Set origin from first non-splay leg
        // For backward legs the logical root is the TO station.
        if (!isSplay && !nameToStation.containsValue(survey.getOrigin())) {
            survey.setOrigin(isBackward ? to : from);
        }

        // Extract promoted legs from inline{} comment
        String commentInstructions = extractCommentInstructions(comment);
        Leg[] promotedFrom = parseInlinePromotedLegs(commentInstructions);

        // Strip the instruction from the comment so it doesn't end up on the leg or station
        if (!commentInstructions.isEmpty()) {
            comment = comment.replace(commentInstructions, "").trim();
        }

        // If no inline{} promoted legs, use whichever raw promoted-leg readings were found -
        // either commented new lines, or a run of repeated real lines (see parseCentreline)
        if (promotedFrom.length == 0 && !rawPromotedLegCandidates.isEmpty()) {
            promotedFrom = rawPromotedLegCandidates.toArray(new Leg[0]);
        }

        // The leg runs from the station that was already known to the newer one. For a backward
        // line the readings were taken from the newer station back to the known one, so they are
        // reversed into the direction the leg is plotted. A splay has an anonymous station.
        Station legFrom = isBackward ? to : from;
        Station newStation = isBackward ? from : to;

        Leg leg;
        if (newStation.isAnonymous()) {
            leg = new Leg(distance, azimuth, inclination, newStation, new Leg[] {});
        } else {
            Leg recorded = new Leg(distance, azimuth, inclination);
            leg = Leg.fromRecordedReading(recorded, newStation, promotedFrom, isBackward);
        }

        if (!comment.isEmpty()) {
            if (useLegComments) {
                // New path: comment belongs to the leg/splay itself
                leg.setComment(comment);
            } else if (leg.hasDestination()) {
                // Legacy path: comment goes on the newer station
                newStation.setComment(comment);
            }
        }

        if (!enabled && isSplay) {
            leg.setEnabled(false);
        }

        legFrom.addOnwardLeg(leg);
        survey.addLegRecord(leg);
        survey.setActiveStation(legFrom);
    }

    /**
     * Detect if a leg was shot backwards.
     *
     * <p>A leg is backward if the FROM station is new (not seen before). Detection is based on
     * POSITION (from/to), not station names/numbers. Loop closures (both stations already known)
     * are not supported by SexyTopo.
     */
    private static boolean isBackwardLeg(
            String fromName, String toName, Map<String, Station> seenStations) {
        boolean fromIsNew = !seenStations.containsKey(fromName);
        boolean toIsNew = !seenStations.containsKey(toName);

        if (fromIsNew && toIsNew) {
            // Both new - shouldn't happen in valid survey, assume forward
            return false;
        }

        if (!fromIsNew && !toIsNew) {
            // Both exist - not valid in SexyTopo (no loop closures), assume forward
            return false;
        }

        // Backward if FROM position has the new station
        return fromIsNew;
    }

    /**
     * Parse promoted legs from commented new lines format.
     *
     * <p>These are shots on commented lines that come AFTER the main leg line.
     *
     * <p>Example: 1 2 5.541 253.93 4.67 #1 2 5.542 73.95 -4.64 #1 2 5.541 73.93 -4.69
     *
     * <p>When {@code useLegComments} is {@code true}, any trailing comment on a precursor line
     * (tokens after the 5 data fields) is stored on the returned {@link Leg}.
     */
    private static List<Leg> parseCommentedNewLinePromotedLegs(
            String[] lines,
            int startIndex,
            String expectedFrom,
            String expectedTo,
            boolean useLegComments) {

        List<Leg> shots = new ArrayList<>();

        // Look at subsequent lines
        for (int i = startIndex + 1; i < lines.length; i++) {
            String line = lines[i].trim();

            // Stop if a non-comment line or empty line
            if (line.isEmpty() || (!line.startsWith("#") && !line.startsWith(";"))) {
                break;
            }

            // Remove the comment character and parse
            String content = line.substring(1).trim();
            String[] fields = content.split("\\s+");

            // Check if this is a matching shot
            if (fields.length >= 5
                    && fields[0].equals(expectedFrom)
                    && fields[1].equals(expectedTo)) {

                try {
                    float distance = Float.parseFloat(fields[2]);
                    float azimuth = Float.parseFloat(fields[3]);
                    float inclination = Float.parseFloat(fields[4]);
                    Leg precursor = new Leg(distance, azimuth, inclination);

                    // If using leg comments, capture any trailing comment on this precursor line
                    if (useLegComments && fields.length > 5) {
                        String tail =
                                String.join(" ", Arrays.copyOfRange(fields, 5, fields.length));
                        if (tail.startsWith(";") || tail.startsWith("#")) {
                            tail = tail.substring(1).trim();
                        }
                        if (!tail.isEmpty()) {
                            precursor.setComment(tail);
                        }
                    }

                    shots.add(precursor);
                } catch (NumberFormatException e) {
                    Log.e("Failed to parse commented new line promoted leg: " + line);
                }
            } else {
                // Different leg, stop looking
                break;
            }
        }

        return shots;
    }

    private static String extractCommentInstructions(String comment) {
        Matcher matcher = COMMENT_INSTRUCTION_REGEX.matcher(comment);
        if (matcher.find()) {
            return matcher.group(1);
        } else {
            return "";
        }
    }

    /**
     * Parse promoted legs from inline{} format.
     *
     * <p>Example: {from: 5.542 73.95 -4.64, 5.541 73.93 -4.69, 5.541 73.92 -4.67}
     */
    private static Leg[] parseInlinePromotedLegs(String commentInstructions) {
        try {
            return parse(commentInstructions);
        } catch (Exception exception) {
            Log.e(exception);
            return new Leg[] {};
        }
    }

    private static Leg[] parse(String instructions) throws Exception {

        if (instructions.equals("")) {
            return new Leg[] {};
        }

        instructions = instructions.replaceFirst("\\{", "").replaceFirst("\\}", "").trim();

        String[] components = instructions.split(":", 2);
        if (components.length < 2) {
            throw new Exception("Cannot parse instructions");
        }
        String tag = components[0];
        String content = components[1];
        List<Leg> legs;
        if (tag.equals("from")) {
            legs = parseFrom(content);
        } else if (tag.equals("backsight")) {
            legs = parseFrom(content);
        } else {
            throw new Exception("Unknown tag: " + tag);
        }

        return legs.toArray(new Leg[] {});
    }

    private static List<Leg> parseFrom(String text) throws Exception {
        List<Leg> legs = new ArrayList<>();
        String[] shotTexts = text.trim().split(",");
        for (String shotText : shotTexts) {
            Leg leg = parseLeg(shotText);
            legs.add(leg);
        }
        return legs;
    }

    private static Leg parseLeg(String text) throws Exception {
        String[] fields = text.trim().split("\\s+");
        if (fields.length != 3) {
            throw new Exception("Expected 3 fields but received " + fields.length);
        }
        float distance = Float.parseFloat(fields[0]);
        float azimuth = Float.parseFloat(fields[1]);
        float inclination = Float.parseFloat(fields[2]);

        return new Leg(distance, azimuth, inclination);
    }
}

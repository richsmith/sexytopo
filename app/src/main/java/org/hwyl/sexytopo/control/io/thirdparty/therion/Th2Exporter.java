package org.hwyl.sexytopo.control.io.thirdparty.therion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.hwyl.sexytopo.control.geometry.BezierFitter;
import org.hwyl.sexytopo.control.io.thirdparty.survextherion.SurvexTherionUtil;
import org.hwyl.sexytopo.control.io.thirdparty.survextherion.SurveyFormat;
import org.hwyl.sexytopo.control.preferences.GeneralPreferences;
import org.hwyl.sexytopo.control.util.TextTools;
import org.hwyl.sexytopo.model.common.Shape;
import org.hwyl.sexytopo.model.geometry.Coord2D;
import org.hwyl.sexytopo.model.geometry.Projection2D;
import org.hwyl.sexytopo.model.geometry.Space;
import org.hwyl.sexytopo.model.sketch.AreaDetail;
import org.hwyl.sexytopo.model.sketch.AutoScalableDetail;
import org.hwyl.sexytopo.model.sketch.CrossSectionDetail;
import org.hwyl.sexytopo.model.sketch.LineDetail;
import org.hwyl.sexytopo.model.sketch.LineType;
import org.hwyl.sexytopo.model.sketch.Sketch;
import org.hwyl.sexytopo.model.sketch.Symbol;
import org.hwyl.sexytopo.model.sketch.SymbolDetail;
import org.hwyl.sexytopo.model.sketch.TextDetail;
import org.hwyl.sexytopo.model.survey.Station;
import org.hwyl.sexytopo.model.survey.Survey;

/**
 * Exports the th2 file for Therion. This file contains: - XTHERION commands which position the XVI
 * image - scrap commands - semantic data (e.g. points like stalactites)
 */
public class Th2Exporter {

    private static final float MIN_CURVE_TOLERANCE = 0.01f;
    private static final float MAX_CURVE_TOLERANCE = 0.1f;

    public static String getContent(
            Survey survey,
            Projection2D projection,
            Space<Coord2D> space,
            String xviFilename,
            Shape innerFrame,
            Shape outerFrame,
            float scale) {
        return getContent(
                survey, projection, space, xviFilename, innerFrame, outerFrame, scale, 1, true);
    }

    public static String getContent(
            Survey survey,
            Projection2D projection,
            Space<Coord2D> space,
            String xviFilename,
            Shape innerFrame,
            Shape outerFrame,
            float scale,
            int scrapCount,
            boolean stationsInFirstScrap) {

        List<String> sections = new ArrayList<>();
        sections.add(TherionExporter.getEncodingText());
        sections.add(getXviBlock(survey, space, xviFilename, outerFrame));

        Sketch sketch = survey.getSketch(projection);
        String baseName = getBaseScrapName(survey);
        String scrapSuffix = getScrapSuffix(projection);

        boolean xsEnabled = GeneralPreferences.isTherionCrossSectionsEnabled();
        Map<String, String> stationNameToXsScrapName =
                xsEnabled
                        ? buildStationNameToXsScrapName(sketch, projection, baseName)
                        : Collections.emptyMap();

        for (int i = 1; i <= scrapCount; i++) {
            String scrapName = formatScrapName(baseName, scrapSuffix, i, scrapCount);
            boolean includeStations = (i == 1) && stationsInFirstScrap;
            boolean includeSketchContent = (i == 1); // sketch content only in first scrap
            sections.add(
                    getScrap(
                            survey,
                            scrapName,
                            projection,
                            sketch,
                            space,
                            innerFrame,
                            scale,
                            includeStations,
                            includeSketchContent,
                            includeStations ? stationNameToXsScrapName : Collections.emptyMap()));
        }

        if (xsEnabled) {
            sections.addAll(
                    getCrossSectionScraps(
                            survey, sketch, projection, stationNameToXsScrapName, scale));
        }

        return TextTools.join("\n\n", sections);
    }

    private static Map<String, String> buildStationNameToXsScrapName(
            Sketch sketch, Projection2D projection, String baseName) {
        Map<String, String> map = new LinkedHashMap<>();
        String xsSuffix = getXsSuffix(projection);
        for (CrossSectionDetail xsDetail : sketch.getCrossSectionDetails()) {
            Station station = xsDetail.getCrossSection().getStation();
            map.put(station.getName(), formatXsScrapName(baseName, xsSuffix, station.getName()));
        }
        return map;
    }

    private static List<String> getCrossSectionScraps(
            Survey survey,
            Sketch sketch,
            Projection2D projection,
            Map<String, String> stationNameToXsScrapName,
            float scale) {
        List<String> scraps = new ArrayList<>();

        List<CrossSectionDetail> crossSections = new ArrayList<>(sketch.getCrossSectionDetails());

        // Sort by station order in survey
        List<Station> orderedStations = survey.getAllStationsInChronoOrder();
        crossSections.sort(
                Comparator.comparingInt(
                        xs -> orderedStations.indexOf(xs.getCrossSection().getStation())));

        float xsScale = sketch.getCrossSectionScale();
        for (CrossSectionDetail xsDetail : crossSections) {
            Station station = xsDetail.getCrossSection().getStation();
            String scrapName = stationNameToXsScrapName.get(station.getName());
            if (scrapName != null) {
                scraps.add(getCrossSectionScrap(survey, scrapName, xsDetail, scale, xsScale));
            }
        }

        return scraps;
    }

    private static String getXsSuffix(Projection2D projection) {
        if (Projection2D.PLAN.equals(projection)) {
            return GeneralPreferences.getTherionPlanXsSuffix();
        } else {
            return GeneralPreferences.getTherionEeXsSuffix();
        }
    }

    private static String formatXsScrapName(
            String baseName, String suffixPattern, String stationName) {
        String suffix = suffixPattern;

        // Replace # patterns with station name
        // If station name is numeric, ## and ### can be zero-padded
        if (suffix.contains("###")) {
            suffix = replaceHashPattern(suffix, "###", stationName, 3);
        } else if (suffix.contains("##")) {
            suffix = replaceHashPattern(suffix, "##", stationName, 2);
        } else if (suffix.contains("#")) {
            suffix = suffix.replace("#", stationName);
        }

        return baseName + suffix;
    }

    private static String replaceHashPattern(
            String suffix, String pattern, String stationName, int padLength) {
        // If station name is numeric, zero-pad it; otherwise just use the name
        try {
            int num = Integer.parseInt(stationName);
            String format = "%0" + padLength + "d";
            return suffix.replace(pattern, String.format(format, num));
        } catch (NumberFormatException e) {
            // Not a number, just replace with the name
            return suffix.replace(pattern, stationName);
        }
    }

    private static String getCrossSectionScrap(
            Survey survey, String name, CrossSectionDetail xsDetail, float scale, float xsScale) {
        List<String> lines = new ArrayList<>();

        // Scale parameter: [px1 py1 px2 py2 rx1 ry1 rx2 ry2 m]
        float realWorldRef = 10.0f;
        float pictureRef = realWorldRef * scale * xsScale;
        // format "WithDot" to ensure Therion-friendly numbers in locales such as FR
        String scaleParam =
                String.format(
                        Locale.US,
                        "[0 0 %s %s 0 0 %s %s m]",
                        TextTools.formatTo2dpWithDot(pictureRef),
                        TextTools.formatTo2dpWithDot(pictureRef),
                        TextTools.formatTo2dpWithDot(realWorldRef),
                        TextTools.formatTo2dpWithDot(realWorldRef));

        String startLine = "scrap " + name + " -projection none -scale " + scaleParam;
        String copyrightLine = SurvexTherionUtil.getCopyrightLine(survey, SurveyFormat.THERION);
        if (!copyrightLine.isEmpty()) {
            // As in getStartScrapLines(): drop the trailing newline, since it's joined onto
            // the previous line with a single "\n" rather than the "\n\n" used elsewhere here.
            startLine = startLine + "\n" + copyrightLine.substring(0, copyrightLine.length() - 1);
        }
        lines.add(startLine);
        // Drawn where the XVI background shows the cross-section, so it lines up in xtherion
        Placement placement = new Placement(xsDetail.getPosition(), xsScale, scale);
        lines.addAll(getSketchCommands(xsDetail.getSketch(), placement, name + "_"));
        lines.add("endscrap");

        return TextTools.join("\n\n", lines);
    }

    private static String getScrapSuffix(Projection2D projection) {
        if (Projection2D.PLAN.equals(projection)) {
            return GeneralPreferences.getTherionPlanScrapSuffix();
        } else {
            return GeneralPreferences.getTherionEeScrapSuffix();
        }
    }

    private static String formatScrapName(
            String baseName, String suffixPattern, int index, int total) {
        String suffix = suffixPattern;

        if (total == 1 && !suffix.contains("#")) {
            // Single scrap, no numbering needed
            return baseName + suffix;
        }

        // Handle ## for zero-padded numbers (01, 02, etc.)
        if (suffix.contains("##")) {
            String paddedNum = String.format("%02d", index);
            suffix = suffix.replace("##", paddedNum);
        } else if (suffix.contains("#")) {
            // Handle # for simple numbers (1, 2, etc.)
            suffix = suffix.replace("#", String.valueOf(index));
        } else if (total > 1) {
            // No placeholder but multiple scraps - append number
            suffix = suffix + index;
        }

        return baseName + suffix;
    }

    public static String getXviBlock(
            Survey survey, Space<Coord2D> space, String filename, Shape outerFrame) {

        List<String> lines = new ArrayList<>();

        // xth_me_area_adjust <Xmin> <Ymin> <Xmax> <Ymax>
        // Xmin, Ymin and Xmax, Ymax are cartesian coordinates of lower left and upper right
        // corners of drawing area
        // format "WithDot" to ensure Therion-friendly numbers in locales such as FR
        lines.add(
                getXviLine(
                        "xth_me_area_adjust",
                        TextTools.formatTo2dpWithDot(outerFrame.getLeft()),
                        TextTools.formatTo2dpWithDot(outerFrame.getBottom()),
                        TextTools.formatTo2dpWithDot(outerFrame.getRight()),
                        TextTools.formatTo2dpWithDot(outerFrame.getTop())));

        Station origin = survey.getOrigin();
        Coord2D originPos = space.getStationMap().get(survey.getOrigin());
        if (originPos == null) {
            return TextTools.join("\n", lines);
        }
        // Survey-frame y is north-positive; XVI/Therion canvas y is down — flip on emit.
        float xPos = originPos.x;
        float yPos = -originPos.y;
        //  xth_me_image_insert {<Xpos> <visibility> <gamma>} {<Ypos> <root>} {<filename>} 0 {}
        //  <Xpos> <Ypos> is the position of the 0,0 point of XVI coordinate system
        //  <visibility> - 0 image is hidden / 1 image is shown
        //  <gamma> - image gamma
        //  <root> - root station name. Can be omitted.
        //  <filename> - name of image file
        //  0 {} - image identifiers, can be 0 {} for all images
        lines.add(
                getXviLine(
                        "xth_me_image_insert",
                        "{" + xPos + " 1 1.0}",
                        "{" + yPos + " " + origin.getName() + "}",
                        "\"" + filename + "\"",
                        0,
                        "{}"));

        // xth_me_area_zoom_to <zoom>
        // where <zoom> is the default zoom factor, when drawing is open in xtherion.
        // Should be 25,50,100,200,400.
        lines.add(getXviLine("xth_me_area_zoom_to", 25));

        return TextTools.join("\n", lines);
    }

    public static String getBaseScrapName(Survey survey) {
        String name = survey.getName();
        name = TextTools.intelligentlySanitise(name);
        return name;
    }

    public static String getScrapName(Survey survey, Projection2D projection) {
        String name = getBaseScrapName(survey);
        String projectionSuffix = projection.getAbbreviation();
        String joiner = "" + TextTools.getJoiner(name);
        return TextTools.join(joiner, name, projectionSuffix);
    }

    public static String getScrap(
            Survey survey,
            String name,
            Projection2D projection,
            Sketch sketch,
            Space<Coord2D> space,
            Shape frame,
            float scale,
            boolean includeStations,
            boolean includeSketchContent,
            Map<String, String> stationNameToXsScrapName) {
        List<String> lines = new ArrayList<>();
        lines.add(getStartScrapLines(survey, name, projection, frame));
        lines.addAll(
                getScrapCommands(
                        survey,
                        sketch,
                        space,
                        scale,
                        includeStations,
                        includeSketchContent,
                        stationNameToXsScrapName));
        lines.add("endscrap");
        return TextTools.join("\n\n", lines);
    }

    public static String getScrap(
            Survey survey,
            String name,
            Projection2D projection,
            Sketch sketch,
            Space<Coord2D> space,
            Shape frame,
            float scale) {
        return getScrap(
                survey,
                name,
                projection,
                sketch,
                space,
                frame,
                scale,
                true,
                true,
                Collections.emptyMap());
    }

    /**
     * Returns the "scrap ... -projection ..." line, followed - on the very next physical line, not
     * separated by a blank line like the rest of this scrap's sections are - by the
     * copyright/licence line, if the trip has either set.
     */
    private static String getStartScrapLines(
            Survey survey, String name, Projection2D projection, Shape frame) {
        String startLine = getStartScrapCommands(name, projection, frame);
        String copyrightLine = SurvexTherionUtil.getCopyrightLine(survey, SurveyFormat.THERION);
        if (copyrightLine.isEmpty()) {
            return startLine;
        }
        // getCopyrightLine() always ends with a single trailing newline; drop it here, since
        // this is joined onto the previous line with a single "\n", not the "\n\n" used to
        // separate the other sections of this scrap.
        return startLine + "\n" + copyrightLine.substring(0, copyrightLine.length() - 1);
    }

    private static String getStartScrapCommands(String name, Projection2D projection, Shape frame) {

        List<String> commands = new ArrayList<>();

        commands.add("scrap " + name);

        String projectionName = "";
        if (Projection2D.PLAN.equals(projection)) {
            projectionName = "plan";
        } else if (Projection2D.EXTENDED_ELEVATION.equals(projection)) {
            projectionName = "extended";
        }
        commands.add("-projection " + projectionName);
        return TextTools.join(" ", commands);
    }

    private static List<String> getScrapCommands(
            Survey survey,
            Sketch sketch,
            Space<Coord2D> space,
            float scale,
            boolean includeStations,
            boolean includeSketchContent,
            Map<String, String> stationNameToXsScrapName) {
        List<String> commands = new ArrayList<>();

        if (includeStations) {
            Map<Station, Coord2D> stationMap = space.getStationMap();
            List<Station> orderedStations = survey.getAllStationsInChronoOrder();
            for (Station station : orderedStations) {
                Coord2D coord = stationMap.get(station);
                if (coord == null) {
                    continue;
                }
                // Inputs are survey-frame (y north-positive); Therion canvas is y-down so flip
                // when emitting. Same convention used for sketch content and section anchors.
                coord = coord.flipVertically().scale(scale);
                commands.add(getPoint(coord.x, coord.y, "station", "-name", station.getName()));

                String xsScrapName = stationNameToXsScrapName.get(station.getName());
                if (xsScrapName != null) {
                    CrossSectionDetail xsDetail = sketch.getCrossSectionDetail(station);
                    Coord2D xsCoord = xsDetail.getPosition().flipVertically().scale(scale);
                    commands.add(getPoint(xsCoord.x, xsCoord.y, "section", "-scrap", xsScrapName));
                }
            }
        }

        if (includeSketchContent) {
            commands.addAll(getSketchCommands(sketch, new Placement(scale), ""));
        }

        return commands;
    }

    /**
     * The text, lines, areas and symbols of a sketch. Area border ids start with idPrefix, so those
     * of different scraps don't clash.
     */
    private static List<String> getSketchCommands(
            Sketch sketch, Placement placement, String idPrefix) {
        List<String> commands = new ArrayList<>();

        if (GeneralPreferences.isXviExportTextEnabled()) {
            for (TextDetail textDetail : sketch.getTextDetails()) {
                Coord2D coord = placement.toCanvas(textDetail.getPosition());
                commands.add(
                        getPoint(
                                coord.x,
                                coord.y,
                                "label",
                                "-text \"",
                                textDetail.getText(),
                                "\" -scale",
                                getScale(textDetail)));
            }
        }

        // semantic lines (walls etc.) can be exported as first-class Therion lines on top
        // of their appearance in the XVI tracing background
        if (GeneralPreferences.isTherionLineExportEnabled()) {
            for (LineDetail lineDetail : sketch.getLineDetails()) {
                if (lineDetail.getLineType().isSemantic()) {
                    commands.add(getLine(lineDetail, placement));
                }
            }
        }

        if (GeneralPreferences.isTherionAreaExportEnabled()) {
            List<AreaDetail> areaDetails = sketch.getAreaDetails();
            for (int i = 0; i < areaDetails.size(); i++) {
                commands.add(getArea(areaDetails.get(i), idPrefix, i + 1, placement));
            }
        }

        if (GeneralPreferences.isXviExportSymbolsEnabled()) {
            for (SymbolDetail symbolDetail : sketch.getSymbolDetails()) {
                Coord2D coord = placement.toCanvas(symbolDetail.getPosition());
                Symbol symbol = symbolDetail.getSymbol();

                List<String> args = new ArrayList<>();
                args.add("-scale " + getScale(symbolDetail));
                if (symbol.isDirectional()) {
                    args.add("-orientation " + symbolDetail.getAngle());
                }
                commands.add(getPoint(coord.x, coord.y, symbol.getTherionName(), args));
            }
        }

        return commands;
    }

    private static String getLine(LineDetail lineDetail, Placement placement) {
        List<String> lines = new ArrayList<>();
        LineType lineType = lineDetail.getLineType();
        lines.add("line " + lineType.getTherionName());

        List<BezierFitter.CubicBezier> curves =
                GeneralPreferences.isTherionBezierLineExportEnabled()
                        ? BezierFitter.fit(lineDetail.getPath(), getCurveTolerance(lineDetail))
                        : Collections.emptyList();

        // Therion requires a slope's l-size (its hachure length) on at least one point; it
        // interpolates along the line from there
        float lineSize = lineType.getTherionLineSize() * placement.unitsPerMetre;

        if (curves.isEmpty()) {
            // each point joined to the last by a straight segment
            boolean isFirstPoint = true;
            for (Coord2D point : lineDetail.getPath()) {
                lines.add("  " + toTh2(point, placement));
                if (isFirstPoint && lineSize > 0) {
                    lines.add("  l-size " + lineSize);
                }
                isFirstPoint = false;
            }
        } else {
            // the first point on its own, then a row per curve: its two control points and end
            lines.add("  " + toTh2(curves.get(0).start, placement));
            if (lineSize > 0) {
                lines.add("  l-size " + lineSize);
            }
            for (BezierFitter.CubicBezier curve : curves) {
                lines.add(
                        "  "
                                + toTh2(curve.control1, placement)
                                + " "
                                + toTh2(curve.control2, placement)
                                + " "
                                + toTh2(curve.end, placement));
            }
        }

        lines.add("endline");
        return TextTools.join("\n", lines);
    }

    /**
     * How far, in metres, a fitted curve may stray from the drawn line: proportional to the line's
     * size, so small details keep their shape and long walls don't end up with needlessly many
     * nodes.
     */
    private static float getCurveTolerance(LineDetail lineDetail) {
        float size = Math.max(lineDetail.getWidth(), lineDetail.getHeight());
        return Math.min(Math.max(size / 200, MIN_CURVE_TOLERANCE), MAX_CURVE_TOLERANCE);
    }

    private static String toTh2(Coord2D point, Placement placement) {
        Coord2D coord = placement.toCanvas(point);
        return coord.x + " " + coord.y;
    }

    /**
     * An area is expressed in Therion as one closed border line per contour, plus an area command
     * referencing them all by id. The borders use the invisible subtype since they are just
     * construction aids, not drawn walls.
     *
     * <p>Each border runs with the filled region on its left in Therion's frame, as xtherion's tick
     * on a line's first point shows it: anticlockwise round the outline, clockwise round a hole.
     */
    private static String getArea(
            AreaDetail areaDetail, String idPrefix, int index, Placement placement) {
        String therionName = areaDetail.getAreaType().getTherionName();

        List<String> lines = new ArrayList<>();
        List<String> ids = new ArrayList<>();

        List<List<Coord2D>> contours = areaDetail.getContours();
        for (int i = 0; i < contours.size(); i++) {
            // one id per contour: water1, water1b, water1c, ...
            String id =
                    idPrefix
                            + therionName
                            + index
                            + (i == 0 ? "" : Character.toString((char) ('a' + i)));
            ids.add(id);
            lines.add("line border:invisible -id " + id + " -close on");
            List<Coord2D> contour = toCanvas(contours.get(i), placement);
            boolean isOutline = i == 0;
            if ((getSignedArea(contour) > 0) != isOutline) {
                contour = reverseLoop(contour);
            }
            for (Coord2D point : contour) {
                lines.add("  " + point.x + " " + point.y);
            }
            // xtherion expects the start point repeated to close the loop
            Coord2D start = contour.get(0);
            lines.add("  " + start.x + " " + start.y);
            lines.add("endline");
        }

        lines.add("area " + therionName);
        for (String id : ids) {
            lines.add("  " + id);
        }
        lines.add("endarea");
        return TextTools.join("\n", lines);
    }

    private static List<Coord2D> toCanvas(List<Coord2D> points, Placement placement) {
        return points.stream().map(placement::toCanvas).collect(Collectors.toList());
    }

    /** Positive if the loop runs anticlockwise (with y up, as on the Therion canvas). */
    private static double getSignedArea(List<Coord2D> loop) {
        int size = loop.size();
        return IntStream.range(0, size)
                        .mapToDouble(
                                i -> {
                                    Coord2D a = loop.get(i);
                                    Coord2D b = loop.get((i + 1) % size);
                                    return (double) a.x * b.y - (double) b.x * a.y;
                                })
                        .sum()
                / 2;
    }

    /** The same loop run the other way, from the same start point. */
    private static List<Coord2D> reverseLoop(List<Coord2D> loop) {
        List<Coord2D> reversed = new ArrayList<>(loop.subList(1, loop.size()));
        Collections.reverse(reversed);
        reversed.add(0, loop.get(0));
        return reversed;
    }

    /**
     * Where sketch content goes on the th2 canvas. A cross-section's sketch is drawn about the
     * cross-section's position, enlarged by the cross-section scale, as it is in the XVI.
     */
    private static final class Placement {
        private final Coord2D origin;
        private final float detailScale;
        private final float scale;
        private final float unitsPerMetre;

        Placement(float scale) {
            this(Coord2D.ORIGIN, 1, scale);
        }

        Placement(Coord2D origin, float detailScale, float scale) {
            this.origin = origin;
            this.detailScale = detailScale;
            this.scale = scale;
            this.unitsPerMetre = detailScale * scale;
        }

        /** Survey y is down relative to the Therion canvas, so it is flipped. */
        Coord2D toCanvas(Coord2D point) {
            return origin.plus(point.scale(detailScale)).scale(scale).flipVertically();
        }
    }

    private static String getPoint(float x, float y, String name, String... args) {
        return getPoint(x, y, name, Arrays.asList(args));
    }

    private static String getPoint(float x, float y, String name, List<String> args) {
        return "point " + x + " " + y + " " + name + " " + TextTools.join(" ", args);
    }

    private static String getScale(AutoScalableDetail detail) {

        float sizeInMetres = detail.getSize();

        // These numbers were determined by creating some stal in Therion
        // at different scales and seeing how big they came out

        // Therion seems to have a small number of sizes available; not sure
        // if there's any way of handling very big symbols

        if (sizeInMetres < 0.45) {
            return "xs"; // appprox 0.4m
        } else if (sizeInMetres < 0.6) {
            return "s"; // approx 0.5m
        } else if (sizeInMetres < 0.9) {
            return "m"; // approx 0.7m
        } else if (sizeInMetres < 1.3) {
            return "l"; // approx 1.1m
        } else {
            return "xl"; // approx 1.5m
        }
    }

    private static String getXviLine(String command, Object... values) {
        List<String> fields = new ArrayList<>();
        fields.add("##XTHERION##");
        fields.add(command);
        for (Object value : values) {
            fields.add(value.toString());
        }
        return TextTools.join(" ", fields);
    }
}

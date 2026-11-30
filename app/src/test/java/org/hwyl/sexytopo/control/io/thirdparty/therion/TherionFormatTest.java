package org.hwyl.sexytopo.control.io.thirdparty.therion;

import java.util.Arrays;
import java.util.Collections;
import org.hwyl.sexytopo.control.survey.SurveyUpdater;
import org.hwyl.sexytopo.model.geometry.ExtendedElevationDirection;
import org.hwyl.sexytopo.model.survey.Leg;
import org.hwyl.sexytopo.model.survey.Survey;
import org.hwyl.sexytopo.model.survey.Trip;
import org.hwyl.sexytopo.testutils.BasicTestSurveyCreator;
import org.junit.Assert;
import org.junit.Test;

public class TherionFormatTest {

    final String TEST_CONTENT =
            "encoding  utf-8\n"
                    + "survey dafung-down-west\n"
                    + "\n"
                    + "input dafung-down-west.th2\n"
                    + "input dafung-down-westEe.th2\n"
                    + "\n"
                    + "centreline"
                    + "\n"
                    + "data normal from to tape compass clino ignoreall\n"
                    + "  extend right\n"
                    + "1.4  8.0  0.0  0.0  0.0  \n"
                    + "#8.0  8.1  13.883  283.04  -5.5  \n"
                    + "#8.0  8.1  13.885  283.08  -5.5  \n"
                    + "#8.0  8.1  13.882  283.08  -5.61  \n"
                    + "8.0  8.1  13.883  283.06  -5.54  Calculated leg from 3 above\n"
                    + "8.1  -  1.566  106.33  82.08  \n"
                    + "endcentreline\n"
                    + "endsurvey";

    @Test
    public void testReplaceCentreline() {
        String updated = TherionFormat.replaceCentreline(TEST_CONTENT, "replacement");
        Assert.assertTrue(updated.contains("replacement"));
        Assert.assertFalse(updated.contains("Calculated"));
    }

    @Test
    public void testReplaceCentrelineDoesNotMergeWithPrecedingLine() {
        // Regression test: the blank line separating the preceding content from the
        // centreline block must be preserved, not swallowed into a single merged line.
        String updated = TherionFormat.replaceCentreline(TEST_CONTENT, "centreline\nreplacement\n");
        String[] lines = updated.split("\n");

        Assert.assertTrue(indexOfLine(lines, "input dafung-down-westEe.th2") >= 0);
        Assert.assertTrue(indexOfLine(lines, "centreline") >= 0);
    }

    @Test
    public void testReplaceCentrelinePreservesTextBeforeBlock() {
        String updated = TherionFormat.replaceCentreline(TEST_CONTENT, "centreline\nreplacement\n");
        Assert.assertTrue(updated.contains("input dafung-down-west.th2"));
        Assert.assertTrue(updated.contains("input dafung-down-westEe.th2"));
    }

    @Test
    public void testReplaceCentrelineHandlesDollarAndBackslash() {
        // Regression test: the replacement is literal text, not a template. A copyright holder
        // or licence containing $ used to be read as a group reference and threw
        // IllegalArgumentException, aborting the export.
        String replacement =
                "centreline\ncopyright 2026 \"Jane $1 & Co\\Ltd\" #\"CC BY 4.0\"\nendcentreline\n";
        String updated = TherionFormat.replaceCentreline(TEST_CONTENT, replacement);

        Assert.assertTrue(updated.contains("Jane $1 & Co\\Ltd"));
    }

    @Test
    public void testReplaceInputsHandlesDollarAndBackslash() {
        String updated = TherionFormat.replaceInputsText(TEST_CONTENT, "input \"a$1\\b.th2\"\n");

        Assert.assertTrue(updated.contains("a$1\\b.th2"));
    }

    @Test
    public void testReplaceInputs() {
        String updated = TherionFormat.replaceInputsText(TEST_CONTENT, "input replacement");
        Assert.assertTrue(updated.contains("input replacement"));
        Assert.assertFalse(updated.contains("dafung-down-west.th2"));
    }

    @Test
    public void testTeamLinesExcludeExplorerRole() {
        Trip trip =
                createTripWithTeam(
                        entry("Alice", Trip.Role.INSTRUMENTS, Trip.Role.EXPLORATION),
                        entry("Bob", Trip.Role.BOOK));
        String result = TherionFormat.getInstance().formatTeamLines(trip);
        Assert.assertTrue(result.contains("team \"Alice\" instruments"));
        Assert.assertFalse(result.contains("explorer"));
        Assert.assertTrue(result.contains("team \"Bob\" notes"));
    }

    @Test
    public void testTeamLinesSkipExplorerOnlyMembers() {
        Trip trip =
                createTripWithTeam(
                        entry("Alice", Trip.Role.INSTRUMENTS), entry("Bob", Trip.Role.EXPLORATION));
        String result = TherionFormat.getInstance().formatTeamLines(trip);
        Assert.assertTrue(result.contains("team \"Alice\" instruments"));
        Assert.assertFalse(result.contains("Bob"));
    }

    @Test
    public void testExploTeamLines() {
        Trip trip =
                createTripWithTeam(
                        entry("Alice", Trip.Role.INSTRUMENTS, Trip.Role.EXPLORATION),
                        entry("Bob", Trip.Role.BOOK));
        String result = TherionFormat.getInstance().formatExploTeamLines(trip);
        Assert.assertTrue(result.contains("explo-team \"Alice\""));
        Assert.assertFalse(result.contains("Bob"));
    }

    @Test
    public void testExploTeamForExplorerOnlyMember() {
        Trip trip = createTripWithTeam(entry("Bob", Trip.Role.EXPLORATION));
        String result = TherionFormat.getInstance().formatExploTeamLines(trip);
        Assert.assertTrue(result.contains("explo-team \"Bob\""));
    }

    @Test
    public void testTeamLinesSkipMembersWithNoRoles() {
        Trip trip = createTripWithTeam(entry("Alice", Trip.Role.INSTRUMENTS), entryNoRoles("Bob"));
        String result = TherionFormat.getInstance().formatTeamLines(trip);
        Assert.assertTrue(result.contains("team \"Alice\" instruments"));
        Assert.assertFalse(result.contains("Bob"));
    }

    @Test
    public void testTeamLinesDogRoleOutputsAssistant() {
        Trip trip = createTripWithTeam(entry("Fido", Trip.Role.DOG));
        String result = TherionFormat.getInstance().formatTeamLines(trip);
        Assert.assertTrue(result.contains("assistant"));
    }

    @Test
    public void testBackwardsLegExportedAsTaken() {
        // Regression test: a leg shot backwards must be exported with the stations and
        // reading as they were physically taken, not as they are stored internally.
        // Internally stored: 1 -> 2, azimuth 225, inclination -10.
        // As taken: from 2 to 1, azimuth 45, inclination 10.
        Survey survey = BasicTestSurveyCreator.createEmptySurvey();
        SurveyUpdater.updateWithNewStation(survey, new Leg(5, 225, -10, true));

        String centrelineData = TherionFormat.getInstance().getCentrelineData(survey);

        Assert.assertTrue(centrelineData.contains("2\t1\t5.000\t45.00\t10.00"));
        Assert.assertFalse(centrelineData.contains("1\t2\t5.000\t225.00\t-10.00"));
    }

    @Test
    public void testPromotedLegsStillExportAsAveragedLinePlusCommentedRawReadings() {
        // Therion can't average repeated legs yet, so it still gets the averaged line
        Survey oneNorth = BasicTestSurveyCreator.createStraightNorthThroughRepeats();

        String centrelineData = TherionFormat.getInstance().getCentrelineData(oneNorth);

        Assert.assertTrue(centrelineData.contains("1\t2\t5.000\t0.00\t0.00"));
        long commentedRawReadingLines =
                Arrays.stream(centrelineData.split("\n"))
                        .filter(line -> line.startsWith("#1\t2\t5.000\t0.00\t0.00"))
                        .count();
        Assert.assertEquals(3, commentedRawReadingLines);
    }

    @Test
    public void testTherionMetadataIncludesInstrumentWhenPresent() {
        Survey survey = new Survey();
        Trip trip = new Trip();
        trip.setInstrument("DistoX2");
        survey.setTrip(trip);

        String metadata = TherionFormat.getInstance().getMetadata(survey);

        Assert.assertTrue(metadata.contains("instrument insts \"DistoX2\""));
        Assert.assertFalse(metadata.contains("#instrument insts \"\""));
    }

    @Test
    public void testTherionMetadataUsesCommentedEmptyInstrumentWhenBlank() {
        Survey survey = new Survey();
        Trip trip = new Trip();
        trip.setInstrument("   ");
        survey.setTrip(trip);

        String metadata = TherionFormat.getInstance().getMetadata(survey);

        Assert.assertTrue(metadata.contains("#instrument insts \"\""));
    }

    @Test
    public void testTherionMetadataSurveyDateUsesDotSeparator() {
        Survey survey = new Survey();
        Trip trip = new Trip();
        trip.setSurveyDate(new java.util.Date(0)); // 1970.01.01
        survey.setTrip(trip);

        String metadata = TherionFormat.getInstance().getMetadata(survey);

        Assert.assertTrue(metadata.contains("date 1970.01.01"));
        Assert.assertFalse(metadata.contains("1970-01-01"));
    }

    @Test
    public void testTherionMetadataExploDateLinkedUsesSurveyDate() {
        Survey survey = new Survey();
        Trip trip = new Trip();
        trip.setSurveyDate(new java.util.Date(0)); // 1970.01.01
        trip.setExplorationDateLinked(true); // default, but explicit for clarity
        survey.setTrip(trip);

        String metadata = TherionFormat.getInstance().getMetadata(survey);

        Assert.assertTrue(metadata.contains("explo-date 1970.01.01"));
        Assert.assertFalse(metadata.contains("#explo-date "));
    }

    @Test
    public void testTherionMetadataExploDateUnlinkedWithDateSet() {
        Survey survey = new Survey();
        Trip trip = new Trip();
        trip.setExplorationDateLinked(false);
        trip.setExplorationDate(new java.util.Date(0)); // 1970.01.01
        survey.setTrip(trip);

        String metadata = TherionFormat.getInstance().getMetadata(survey);

        Assert.assertTrue(metadata.contains("explo-date 1970.01.01"));
        Assert.assertFalse(metadata.contains("#explo-date "));
    }

    @Test
    public void testTherionMetadataExploDateUnlinkedEmptyUsesCommentedPlaceholder() {
        Survey survey = new Survey();
        Trip trip = new Trip();
        trip.setExplorationDateLinked(false);
        trip.setExplorationDate(null);
        survey.setTrip(trip);

        String metadata = TherionFormat.getInstance().getMetadata(survey);

        Assert.assertTrue(metadata.contains("#explo-date "));
    }

    @Test
    public void testCopyrightLineIsImmediatelyAfterCentreline() {
        Survey survey = new Survey();
        Trip trip = new Trip();
        trip.setCopyrightHolder("Caver Jane");
        trip.setLicence("CC BY 4.0");
        survey.setTrip(trip);

        String updated =
                TherionFormat.getInstance()
                        .updateOriginalContent(survey, TEST_CONTENT, Collections.emptyList());
        String[] lines = updated.split("\n");

        int centrelineIndex = indexOfLine(lines, "centreline");
        Assert.assertTrue("centreline line not found", centrelineIndex >= 0);

        String expectedCopyrightLine = TherionFormat.getInstance().getCopyrightLine(survey).trim();
        Assert.assertEquals(expectedCopyrightLine, lines[centrelineIndex + 1]);
    }

    @Test
    public void testNoCopyrightLineWhenTripHasNeitherCopyrightNorLicence() {
        Survey survey = new Survey();
        Trip trip = new Trip();
        survey.setTrip(trip);

        String updated =
                TherionFormat.getInstance()
                        .updateOriginalContent(survey, TEST_CONTENT, Collections.emptyList());

        Assert.assertFalse(updated.contains("copyright"));
    }

    private static int indexOfLine(String[] lines, String target) {
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].equals(target)) {
                return i;
            }
        }
        return -1;
    }

    private static Trip.TeamEntry entry(String name, Trip.Role... roles) {
        return new Trip.TeamEntry(name, Arrays.asList(roles));
    }

    private static Trip.TeamEntry entryNoRoles(String name) {
        return new Trip.TeamEntry(name, Collections.<Trip.Role>emptyList());
    }

    private static Trip createTripWithTeam(Trip.TeamEntry... entries) {
        Trip trip = new Trip();
        trip.setTeam(Arrays.asList(entries));
        return trip;
    }

    @Test
    public void testSurveyStartingLeftGetsAnExtendLeftForTheOrigin() {
        Survey survey = BasicTestSurveyCreator.createStraightNorth();
        survey.getOrigin().setExtendedElevationDirection(ExtendedElevationDirection.LEFT);

        String commands = TherionFormat.getInstance().getExtendCommands(survey);

        Assert.assertTrue(commands, commands.startsWith("extend start 1\nextend left 1\n"));
    }

    @Test
    public void testSurveyStartingRightNeedsOnlyTheStart() {
        Survey survey = BasicTestSurveyCreator.createStraightNorth();

        String commands = TherionFormat.getInstance().getExtendCommands(survey);

        Assert.assertEquals("extend start 1\n", commands);
    }
}

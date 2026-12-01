package org.hwyl.sexytopo.control.preferences;

import org.junit.Assert;
import org.junit.Test;

public class LengthUnitTest {

    private static final float DELTA = 0.0001f;

    @Test
    public void testMetresAreUnchanged() {
        Assert.assertEquals(12.345f, LengthUnit.METRES.fromMetres(12.345f), DELTA);
        Assert.assertEquals(12.345f, LengthUnit.METRES.toMetres(12.345f), DELTA);
    }

    @Test
    public void testFeetFromMetres() {
        Assert.assertEquals(10.0f, LengthUnit.FEET.fromMetres(3.048f), DELTA);
    }

    @Test
    public void testFeetToMetres() {
        Assert.assertEquals(3.048f, LengthUnit.FEET.toMetres(10.0f), DELTA);
    }

    @Test
    public void testFeetRoundTrip() {
        float metres = 7.123f;
        Assert.assertEquals(
                metres, LengthUnit.FEET.toMetres(LengthUnit.FEET.fromMetres(metres)), DELTA);
    }

    @Test
    public void testPreferenceValuesAreRecognised() {
        Assert.assertEquals(LengthUnit.METRES, LengthUnit.fromPreferenceValue("metres"));
        Assert.assertEquals(LengthUnit.FEET, LengthUnit.fromPreferenceValue("feet"));
    }

    @Test
    public void testUnknownPreferenceValueFallsBackToMetres() {
        Assert.assertEquals(LengthUnit.METRES, LengthUnit.fromPreferenceValue("cubits"));
        Assert.assertEquals(LengthUnit.METRES, LengthUnit.fromPreferenceValue(null));
    }

    @Test
    public void testDefaultsToMetresWithoutPreferences() {
        Assert.assertEquals(LengthUnit.METRES, GeneralPreferences.getLengthUnit());
    }
}

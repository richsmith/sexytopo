package org.hwyl.sexytopo.control.preferences;

import android.content.Context;
import androidx.annotation.StringRes;
import org.hwyl.sexytopo.R;

public enum LengthUnit {
    METRES("metres", 1.0f, R.string.unit_metres_symbol),
    FEET("feet", 0.3048f, R.string.unit_feet_symbol);

    private final String preferenceValue;
    private final float metresPerUnit;
    private final int symbolStringId;

    LengthUnit(String preferenceValue, float metresPerUnit, @StringRes int symbolStringId) {
        this.preferenceValue = preferenceValue;
        this.metresPerUnit = metresPerUnit;
        this.symbolStringId = symbolStringId;
    }

    /** A length in metres, in this unit. */
    public float fromMetres(float metres) {
        return metres / metresPerUnit;
    }

    /** A length in this unit, in metres. */
    public float toMetres(float length) {
        return length * metresPerUnit;
    }

    public int getSymbolStringId() {
        return symbolStringId;
    }

    /** Fills a label such as "Distance (%1$s)" with this unit's symbol. */
    public String label(Context context, @StringRes int formatStringId) {
        return context.getString(formatStringId, context.getString(symbolStringId));
    }

    public static LengthUnit fromPreferenceValue(String value) {
        for (LengthUnit unit : values()) {
            if (unit.preferenceValue.equals(value)) {
                return unit;
            }
        }
        return METRES;
    }
}

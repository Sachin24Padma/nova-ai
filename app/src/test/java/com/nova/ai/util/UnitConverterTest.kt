package com.nova.ai.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UnitConverterTest {
    @Test fun length() {
        assertEquals(1.609344, UnitConverter.convert(1.0, "mile", "km"), 1e-9)
        assertEquals(12.0, UnitConverter.convert(1.0, "ft", "in"), 1e-9)
    }

    @Test fun massVolumeSpeedData() {
        assertEquals(2.20462, UnitConverter.convert(1.0, "kg", "lb"), 1e-4)
        assertEquals(1000.0, UnitConverter.convert(1.0, "L", "ml"), 1e-9)
        assertEquals(100.0, UnitConverter.convert(27.7778, "m/s", "km/h"), 1e-3)
        assertEquals(1024.0, UnitConverter.convert(1.0, "GB", "MB"), 1e-9)
        assertEquals(90.0, UnitConverter.convert(1.5, "hours", "minutes"), 1e-9)
    }

    @Test fun temperature() {
        assertEquals(212.0, UnitConverter.convert(100.0, "°C", "F"), 1e-9)
        assertEquals(0.0, UnitConverter.convert(32.0, "fahrenheit", "celsius"), 1e-9)
        assertEquals(273.15, UnitConverter.convert(0.0, "c", "kelvin"), 1e-9)
    }

    @Test fun errors() {
        assertThrows(UnitConverter.UnitException::class.java) { UnitConverter.convert(1.0, "kg", "km") }
        assertThrows(UnitConverter.UnitException::class.java) { UnitConverter.convert(1.0, "parsec", "km") }
    }
}

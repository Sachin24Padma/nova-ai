package com.nova.ai.util

/** Offline unit conversion across common categories (unit tested). */
object UnitConverter {

    class UnitException(message: String) : Exception(message)

    private data class UnitDef(val category: String, val factor: Double)

    private val units: Map<String, UnitDef> = buildMap {
        fun add(category: String, factor: Double, vararg names: String) = names.forEach { put(it, UnitDef(category, factor)) }
        // length (metre)
        add("length", 1.0, "m", "meter", "meters", "metre", "metres")
        add("length", 1000.0, "km", "kilometer", "kilometers", "kilometre", "kilometres")
        add("length", 0.01, "cm", "centimeter", "centimeters")
        add("length", 0.001, "mm", "millimeter", "millimeters")
        add("length", 1609.344, "mi", "mile", "miles")
        add("length", 0.9144, "yd", "yard", "yards")
        add("length", 0.3048, "ft", "foot", "feet")
        add("length", 0.0254, "in", "inch", "inches")
        // mass (kilogram)
        add("mass", 1.0, "kg", "kilogram", "kilograms", "kilo", "kilos")
        add("mass", 0.001, "g", "gram", "grams")
        add("mass", 1e-6, "mg", "milligram", "milligrams")
        add("mass", 0.45359237, "lb", "lbs", "pound", "pounds")
        add("mass", 0.028349523125, "oz", "ounce", "ounces")
        add("mass", 1000.0, "t", "tonne", "tonnes", "ton", "tons")
        // volume (litre)
        add("volume", 1.0, "l", "liter", "liters", "litre", "litres")
        add("volume", 0.001, "ml", "milliliter", "milliliters", "millilitre", "millilitres")
        add("volume", 3.785411784, "gal", "gallon", "gallons")
        add("volume", 0.2365882365, "cup", "cups")
        add("volume", 0.0295735295625, "floz", "fl_oz")
        // speed (m/s)
        add("speed", 1.0, "m/s", "mps")
        add("speed", 1 / 3.6, "km/h", "kmh", "kph")
        add("speed", 0.44704, "mph")
        add("speed", 0.514444, "knot", "knots", "kn")
        // area (m²)
        add("area", 1.0, "m2", "sqm", "square_meter", "square_meters")
        add("area", 1e6, "km2", "sqkm")
        add("area", 0.09290304, "ft2", "sqft", "square_feet")
        add("area", 4046.8564224, "acre", "acres")
        add("area", 10000.0, "ha", "hectare", "hectares")
        // data (byte)
        add("data", 1.0, "b", "byte", "bytes")
        add("data", 1024.0, "kb", "kilobyte", "kilobytes")
        add("data", 1024.0 * 1024, "mb", "megabyte", "megabytes")
        add("data", 1024.0 * 1024 * 1024, "gb", "gigabyte", "gigabytes")
        add("data", 1024.0 * 1024 * 1024 * 1024, "tb", "terabyte", "terabytes")
        // time (second)
        add("time", 1.0, "s", "sec", "second", "seconds")
        add("time", 60.0, "min", "minute", "minutes")
        add("time", 3600.0, "h", "hr", "hour", "hours")
        add("time", 86400.0, "day", "days")
        add("time", 604800.0, "week", "weeks")
    }

    private val temperature = setOf("c", "celsius", "f", "fahrenheit", "k", "kelvin")

    fun convert(value: Double, from: String, to: String): Double {
        val f = from.trim().lowercase().replace("°", "").replace(" ", "_")
        val t = to.trim().lowercase().replace("°", "").replace(" ", "_")
        if (f in temperature && t in temperature) return temperature(value, f.first(), t.first())
        val a = units[f] ?: throw UnitException("Unknown unit '$from'")
        val b = units[t] ?: throw UnitException("Unknown unit '$to'")
        if (a.category != b.category) throw UnitException("Can't convert ${a.category} to ${b.category}")
        return value * a.factor / b.factor
    }

    private fun temperature(v: Double, from: Char, to: Char): Double {
        val celsius = when (from) {
            'c' -> v
            'f' -> (v - 32) * 5 / 9
            else -> v - 273.15
        }
        return when (to) {
            'c' -> celsius
            'f' -> celsius * 9 / 5 + 32
            else -> celsius + 273.15
        }
    }
}

package com.nova.ai.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CalculatorTest {
    private fun eval(s: String) = Calculator.evaluate(s)

    @Test fun precedenceAndParentheses() {
        assertEquals(14.0, eval("2 + 3 * 4"), 1e-9)
        assertEquals(20.0, eval("(2 + 3) * 4"), 1e-9)
        assertEquals(7.0, eval("10 - 6 / 2"), 1e-9)
    }

    @Test fun powerIsRightAssociativeAndUnaryMinus() {
        assertEquals(512.0, eval("2^3^2"), 1e-9)
        assertEquals(-4.0, eval("-2*2"), 1e-9)
        assertEquals(6.0, eval("3 - -3"), 1e-9)
    }

    @Test fun functionsAndConstants() {
        assertEquals(12.0, eval("sqrt(144)"), 1e-9)
        assertEquals(1.0, eval("sin(90)"), 1e-9)
        assertEquals(2.0, eval("log(100)"), 1e-9)
        assertEquals(Math.PI * 2, eval("2pi".replace("2pi", "2*pi")), 1e-9)
        assertEquals(1.0, eval("ln(e)"), 1e-9)
    }

    @Test fun unicodeOperatorsAndThousandsSeparators() {
        assertEquals(6.0, eval("2 × 3"), 1e-9)
        assertEquals(2.0, eval("10 ÷ 5"), 1e-9)
        assertEquals(2000.0, eval("1,000 * 2"), 1e-9)
    }

    @Test fun errors() {
        assertThrows(Calculator.CalcException::class.java) { eval("1/0") }
        assertThrows(Calculator.CalcException::class.java) { eval("(1+2") }
        assertThrows(Calculator.CalcException::class.java) { eval("foo(2)") }
        assertThrows(Calculator.CalcException::class.java) { eval("2 +") }
        assertThrows(Calculator.CalcException::class.java) { eval("sqrt(-1)") }
    }

    @Test fun formatting() {
        assertEquals("42", Calculator.format(42.0))
        assertEquals("0.5", Calculator.format(0.5))
        assertEquals("0.3333333333", Calculator.format(1.0 / 3))
    }
}

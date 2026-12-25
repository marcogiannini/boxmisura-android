package com.marcosbox.boxmisura.core

import java.io.File
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CoreTest {
    /** Fotocamera simulata che guarda il piano z = 0, la stessa dei test in Rust. */
    private fun shot(x: Double, y: Double, z: Double = 0.0): P {
        val vx = x + 3.0; val vy = y - 8.0; val vz = z + 16.0
        val s = sin(0.35); val c = cos(0.35)
        val ax = c * vx - s * vz; val az = s * vx + c * vz
        val s2 = sin(-0.3); val c2 = cos(-0.3)
        val by = c2 * vy - s2 * az; val bz = s2 * vy + c2 * az
        return P(2000 + 3000 * ax / bz, 1500 + 3000 * by / bz)
    }
    private fun rect(x: Double, y: Double, w: Double, h: Double, z: Double = 0.0) = listOf(shot(x, y, z), shot(x + w, y, z), shot(x + w, y + h, z), shot(x, y + h, z))
    private val quad = rect(1.0, 1.0, 9.0, 6.0)
    private fun example() = ZipFile(File("src/main/assets/esempio.boxmisura")).use { z -> Project.fromJson(z.getInputStream(z.getEntry("project.json")).readBytes().decodeToString()) }

    @Before fun italiano() = Locale.setDefault(Locale.ITALY)

    @Test fun dueMisureDannoDimensioniEsatte() {
        val refs = listOf(Ref(shot(4.0, 8.0), shot(5.2, 8.0), 1.2), Ref(shot(4.0, 8.0), shot(4.0, 5.6), 2.4))
        val pl = Plane.of(4000.0, 3000.0, 0.0, null, quad, refs)!!
        assertTrue(pl.twoDirections)
        val m = rect(2.5, 3.0, 1.3, 1.6).map { pl.toMetric(it)!! }
        assertEquals(1.3, Geom.dist(m[0], m[1]), 1e-6)
        assertEquals(1.6, Geom.dist(m[1], m[2]), 1e-6)
    }

    @Test fun unaMisuraConFocaleOProspettiva() {
        val refs = listOf(Ref(shot(4.0, 8.0), shot(5.2, 8.0), 1.2))
        for ((f, src) in listOf(3000.0 / 5000 * 43.2666 to FocalSource.EXIF, null to FocalSource.PERSPECTIVE)) {
            val pl = Plane.of(4000.0, 3000.0, 0.0, f, quad, refs)!!
            assertEquals(src, pl.focal)
            val m = rect(2.5, 3.0, 1.3, 1.6).map { pl.toMetric(it)!! }
            assertEquals(1.6, Geom.dist(m[1], m[2]), 1e-4)
        }
    }

    @Test fun andataERitornoConDistorsione() {
        for (k in listOf(-0.2, 0.0, 0.15)) {
            val pl = Plane.of(4000.0, 3000.0, k, null, quad, emptyList())!!
            val v = P(700.0, 900.0)
            assertEquals(0.0, Geom.dist(v, pl.toPhoto(pl.toMetric(v)!!)!!), 1e-6)
        }
    }

    @Test fun ordineDeiPunti() {
        val w = listOf(P(0.0, 0.0), P(10.0, 1.0), P(11.0, 8.0), P(1.0, 9.0))
        assertEquals(w, Geom.orderQuad(listOf(w[2], w[0], w[3], w[1])))
        assertFalse(Geom.isConvex(listOf(P(0.0, 0.0), P(10.0, 0.0), P(2.0, 2.0), P(0.0, 10.0))))
    }

    @Test fun progettoDelComputer() {
        val p = example()
        val pl = p.solve()!!
        for ((n, w, h) in listOf(Triple("Facciata 1", 12.0, 9.0), Triple("Portone", 1.6, 2.6), Triple("Balcone 1", 3.2, 1.0))) {
            val m = p.measure(pl, p.items.first { it.name == n })!!
            assertEquals(n, w, m.width, 0.005)
            assertEquals(n, h, m.height, 0.005)
        }
        assertEquals(83.74, p.totals(pl).net, 0.02)
        assertEquals(p, Project.fromJson(p.toJson()))
    }

    @Test fun vuotoPerPieno() {
        val p = example().copy(minOpening = 1.9)
        val t = p.totals(p.solve()!!)
        assertEquals(108 - 2 * 2.76 - 4.16 - 1.98, t.net, 0.02)
        assertEquals(0, t.outside)
    }

    @Test fun esportazioni() {
        var p = example()
        p = p.copy(items = p.items.mapIndexed { i, it -> if (i == 1) it.copy(name = "=1+1; è") else it })
        val pl = p.solve()!!
        val d = Export.dxf(p, pl)
        assertTrue(d.all { it.code < 128 } && d.endsWith("EOF\n"))
        assertTrue(Export.csv(p, pl), Export.csv(p, pl).contains("\"'=1+1; è\";Finestra;1,20;1,50;1,80;5,40;;"))
    }

    @Test fun fotopiano() {
        val p = Project("a", "a.jpg", 100, 50, plane = listOf(P(10.0, 10.0), P(90.0, 10.0), P(90.0, 40.0), P(10.0, 40.0)), refs = listOf(Ref(P(10.0, 10.0), P(90.0, 10.0), 8.0)))
        val pl = p.solve()!!
        val r = Rectify.render(IntArray(100 * 50) { 0xFF102030.toInt() }, 100, 50, p, pl, Rectify.extent(p, pl)!!, 300)
        assertEquals(0xFF102030.toInt(), r.pixels[r.height / 2 * r.width + r.width / 2])
        assertEquals(2.0, r.width.toDouble() / r.height, 0.1)
    }
}

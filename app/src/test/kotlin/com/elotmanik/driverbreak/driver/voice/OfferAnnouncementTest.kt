package com.elotmanik.driverbreak.driver.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class OfferAnnouncementTest {

    @Test
    fun distanceIsRoundedTo50Meters() {
        assertEquals(200, spokenDistanceMeters(212))
        assertEquals(250, spokenDistanceMeters(238))
        assertEquals(500, spokenDistanceMeters(500))
        assertEquals(50, spokenDistanceMeters(3))
    }

    @Test
    fun honestParkingWordingIsKept() {
        assertEquals(
            ParkingLine.Merchant("stationnement souvent disponible"),
            parkingLine("  stationnement souvent disponible. "),
        )
        assertEquals(ParkingLine.Merchant("parking privé réservé aux clients"), parkingLine("parking privé réservé aux clients"))
        // Whole words only: these do not promise a spot.
        assertEquals(ParkingLine.Merchant("clients rassurés : parking voisin"), parkingLine("clients rassurés : parking voisin"))
        assertEquals(ParkingLine.Merchant("parking de l'assurance en face"), parkingLine("parking de l'assurance en face"))
    }

    @Test
    fun parkingPromisesAreReplacedByTheHonestDefault() {
        listOf(
            "Place garantie devant", "toujours de la place", "Stationnement assuré", "places assurées", "parking promis",
        ).forEach {
            assertEquals(it, ParkingLine.HonestDefault, parkingLine(it))
        }
    }

    @Test
    fun blankParkingSaysNothingAboutParking() {
        assertEquals(ParkingLine.None, parkingLine(""))
        assertEquals(ParkingLine.None, parkingLine(" . "))
    }
}

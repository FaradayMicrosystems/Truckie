package app.truckie.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AddressMatchTest {
    private val p = LatLng(-27.3, 153.0)

    @Test fun findsTheHouseNumber() {
        assertEquals("258", AddressMatch.houseNumber("258 Leitchs Road Brendale"))
        assertEquals("12", AddressMatch.houseNumber("4/12 Smith St Newtown"))
        assertEquals("8", AddressMatch.houseNumber("Unit 4, 8 Wattle Avenue"))
        assertEquals("8", AddressMatch.houseNumber("Unit 4 8 Wattle Avenue"))
        assertEquals("12a", AddressMatch.houseNumber("12A King St"))
        assertEquals(null, AddressMatch.houseNumber("Brendale QLD 4500"))
        assertEquals(null, AddressMatch.houseNumber("Westfield Chermside"))
    }

    @Test fun numberMustMatchExactly() {
        assertTrue(AddressMatch.hasNumber("258 Leitchs Rd, Brendale QLD 4500, Australia", "258"))
        assertFalse(AddressMatch.hasNumber("Leitchs Rd, Brendale QLD 4500, Australia", "258"))
        assertFalse(AddressMatch.hasNumber("Brendale QLD 4500", "500"))
        assertFalse(AddressMatch.hasNumber("1258 Leitchs Rd", "258"))
    }

    @Test fun ranksHouseLevelAnswersFirst() {
        val street = Place("Leitchs Rd, Brendale QLD 4500", p)
        val house = Place("258 Leitchs Rd, Brendale QLD 4500", p)
        assertEquals(listOf(house, street), AddressMatch.rank("258 Leitchs Road Brendale", listOf(street, house)))
    }

    @Test fun keepsWhatWasSaidWhenTheGeocoderLostTheNumber() {
        val suburb = Place("Brendale QLD 4500, Australia", p)
        assertEquals("258 Leitchs Road Brendale", AddressMatch.addressFor("258 leitchs road brendale", suburb))
        val house = Place("258 Leitchs Rd, Brendale QLD 4500, Australia", p)
        assertEquals(house.label, AddressMatch.addressFor("258 Leitchs Road Brendale", house))
        val shop = Place("Westfield Chermside, Gympie Rd", p)
        assertEquals(shop.label, AddressMatch.addressFor("Westfield Chermside", shop))
    }
}

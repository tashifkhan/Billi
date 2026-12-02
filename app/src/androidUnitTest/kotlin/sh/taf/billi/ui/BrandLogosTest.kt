package sh.taf.billi.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import sh.taf.billi.resources.Res
import sh.taf.billi.resources.ic_brand_cultfit
import sh.taf.billi.resources.ic_brand_netflix
import sh.taf.billi.resources.ic_brand_swiggy
import sh.taf.billi.ui.components.BrandLogos

/** Whole-word, longest-key matching, so short keys don't land inside other names. */
class BrandLogosTest {
    @Test
    fun findsTheBrandInMessyMerchantNames() {
        assertEquals(Res.drawable.ic_brand_netflix, BrandLogos.find("NETFLIX.COM"))
        assertEquals(Res.drawable.ic_brand_netflix, BrandLogos.find("Netflix"))
        assertEquals(Res.drawable.ic_brand_cultfit, BrandLogos.find("Cult.fit"))
        assertEquals(Res.drawable.ic_brand_swiggy, BrandLogos.find("UPI/SWIGGY/12345"))
    }

    @Test
    fun shortKeysDontMatchInsideOtherWords() {
        // "lic" sits inside "slice", "cred" inside "credited" and "incredible".
        assertNull(BrandLogos.find("Incredible Interiors"))
        assertNull(BrandLogos.find("Amount credited"))
        assertNull(BrandLogos.find("Ramesh"))
        assertNull(BrandLogos.find(""))
    }
}

package dz.hrez.app

import dz.hrez.app.data.Images
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoSizeTest {
    @Test fun aBigPhotoIsDecodedSmallerButNotBelowTheEmailSize() {
        // 32 MP front camera, 6528 px long side: 1/4 gives 1632 px, 1/8 would drop below 1280.
        assertEquals(4, Images.sampleFor(6528, 1280))
        assertEquals(2, Images.sampleFor(4000, 1280))
    }

    @Test fun aSmallPhotoIsDecodedAtFullSize() {
        assertEquals(1, Images.sampleFor(1280, 1280))
        assertEquals(1, Images.sampleFor(640, 1280))
        assertEquals(1, Images.sampleFor(0, 1280))
    }
}

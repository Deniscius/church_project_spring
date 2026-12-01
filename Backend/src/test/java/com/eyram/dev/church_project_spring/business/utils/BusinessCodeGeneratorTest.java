package com.eyram.dev.church_project_spring.business.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BusinessCodeGeneratorTest {

    @Test
    void generatedTrackingCodeUsesFiftyBitToken() {
        String code = BusinessCodeGenerator.demandeCode("Saint Joseph");

        assertTrue(code.matches("^MS-SJ-[A-HJ-NP-Z2-9]{10}$"));
    }

    @Test
    void normalizesNewTrackingCodeWithOrWithoutSeparators() {
        assertEquals(
                "MS-SJ-K7M2XQ8W4P",
                BusinessCodeGenerator.normalizeDemandeTrackingCode("ms sj k7m2xq8w4p")
        );
    }

    @Test
    void keepsCompatibilityWithHistoricalSixCharacterCodes() {
        assertEquals(
                "MS-SJ-K7M2XQ",
                BusinessCodeGenerator.normalizeDemandeTrackingCode("mssjk7m2xq")
        );
        assertEquals(
                "MS-K7M2XQ",
                BusinessCodeGenerator.normalizeDemandeTrackingCode("k7m2xq")
        );
    }
    @org.junit.jupiter.api.Test
    void normalizesWorkstationReferencesWithoutChangingTheIdentity(){
        org.assertj.core.api.Assertions.assertThat(BusinessCodeGenerator.normalizeDemandeTrackingCode("msl 731c7ab42fae4d78a17b0ff7653f4501")).isEqualTo("MSL-731C7AB4-2FAE-4D78-A17B-0FF7653F4501");
    }

}

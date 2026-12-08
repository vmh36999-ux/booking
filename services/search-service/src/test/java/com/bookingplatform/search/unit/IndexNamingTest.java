package com.bookingplatform.search.unit;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.search.infrastructure.elasticsearch.EsIndexAdmin;
import org.junit.jupiter.api.Test;

class IndexNamingTest {

    @Test
    void theNextIndexIsTheCurrentVersionPlusOne() {
        assertThat(EsIndexAdmin.nextName("properties_v1")).isEqualTo("properties_v2");
        assertThat(EsIndexAdmin.nextName("properties_v9")).isEqualTo("properties_v10");
        assertThat(EsIndexAdmin.nextName("p1a2b3c4d_v3")).isEqualTo("p1a2b3c4d_v4");
    }

    @Test
    void aNameWithoutAVersionGetsTheSuffixV2() {
        assertThat(EsIndexAdmin.nextName("properties")).isEqualTo("properties_v2");
    }
}

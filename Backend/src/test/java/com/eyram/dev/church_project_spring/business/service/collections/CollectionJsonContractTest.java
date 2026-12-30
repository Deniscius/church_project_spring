package com.eyram.dev.church_project_spring.business.service.collections;

import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static com.eyram.dev.church_project_spring.business.service.collections.CollectionModels.*;

class CollectionJsonContractTest {
    final ObjectMapper json=tools.jackson.databind.json.JsonMapper.builder().build();
    @Test void decimalAndStringAmountsAreRejectedRatherThanRounded(){
        for(String amount:new String[]{"1.5","1.0","\"100\"","true"})assertThatThrownBy(()->json.readValue("{\"categoryCode\":\"FIRST\",\"place\":\"Église\",\"amount\":"+amount+"}",Line.class)).isInstanceOf(tools.jackson.core.JacksonException.class);
    }
    @Test void blankAndExplicitZeroRemainDistinct()throws Exception {
        assertThat(json.readValue("{\"amount\":null}",Line.class).amount()).isNull();
        assertThat(json.readValue("{\"amount\":0}",Line.class).amount()).isZero();
    }
    @Test void declaredTotalIsAlsoAnExactInteger(){
        assertThatThrownBy(()->json.readValue("{\"declaredTotal\":100.9}",Draft.class)).isInstanceOf(tools.jackson.core.JacksonException.class);
    }
}

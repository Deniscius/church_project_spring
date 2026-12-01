package com.eyram.dev.church_project_spring.business.service.collections;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import java.io.IOException;

/** Never silently round a JSON decimal amount or coerce a string into money. */
public final class WholeFrancAmountDeserializer extends StdDeserializer<Long> {
    public WholeFrancAmountDeserializer(){super(Long.class);}
    @Override public Long deserialize(JsonParser parser,DeserializationContext context)throws IOException {
        if(parser.currentToken()!=JsonToken.VALUE_NUMBER_INT)throw JsonMappingException.from(parser,"Le montant doit être un entier JSON en francs CFA, sans décimales.");
        return parser.getLongValue();
    }
}

package com.eyram.dev.church_project_spring.business.service.collections;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.deser.std.StdDeserializer;

/** Never silently round a JSON decimal amount or coerce a string into money. */
public final class WholeFrancAmountDeserializer extends StdDeserializer<Long> {
    public WholeFrancAmountDeserializer(){super(Long.class);}
    @Override public Long deserialize(JsonParser parser,DeserializationContext context) {
        if(parser.currentToken()!=JsonToken.VALUE_NUMBER_INT)throw DatabindException.from(parser,"Le montant doit être un entier JSON en francs CFA, sans décimales.");
        return parser.getLongValue();
    }
}

package com.ujjaval.ecommerce.selleraccountservice.entity.nosql;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Getter
@Setter
@ToString
public class SellerMessage {

    /** Thread id to the messages of that thread, oldest first. Keys are strings because Mongo keys must be. */
    private Map<String, List<SellerMessageDetails>> msgThreadMap = new LinkedHashMap<>();

    public List<SellerMessageDetails> thread(String threadId) {
        return msgThreadMap.computeIfAbsent(threadId, k -> new ArrayList<>());
    }
}

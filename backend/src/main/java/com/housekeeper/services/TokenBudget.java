package com.housekeeper.services;

import com.housekeeper.dto.ContextPolicy;
import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.*;
import java.util.*;
import tools.jackson.databind.ObjectMapper;

/** Per-request estimates. Provider usage remains authoritative for billing. */
final class TokenBudget {
    private static final EncodingRegistry REGISTRY=Encodings.newLazyEncodingRegistry();
    private final Encoding encoding;
    private final ObjectMapper json;
    final int limit, reply, tools;
    final ContextPolicy policy;

    TokenBudget(String model,int limit,boolean inventory,ContextPolicy policy,ObjectMapper json) {
        this(model,limit,inventory?InventoryTools.TOOLS:List.of(),policy,json);
    }
    final List<Object> definitions;
    TokenBudget(String model,int limit,List<Object> definitions,ContextPolicy policy,ObjectMapper json) {
        this.definitions=definitions;
        this.limit=limit;
        this.policy=policy;
        this.json=json;
        encoding=REGISTRY.getEncoding(model.startsWith("gpt-3") || model.startsWith("gpt-4-")
                || model.equals("gpt-4") ? EncodingType.CL100K_BASE : EncodingType.O200K_BASE);
        reply=policy.portion(limit,policy.replyPct());
        tools=definitions.isEmpty()?0:count(json.writeValueAsString(definitions));
    }

    int count(String text) { return encoding.countTokensOrdinary(text); }
    int message(String text) { return 4+count(text); }
    int available() { return limit-reply-tools-3; }
    String clip(String text,int max) {
        if(max<=0) return "";
        var encoded=encoding.encodeOrdinary(text,max);
        return encoded.isTruncated()?encoding.decode(encoded.getTokens()):text;
    }

    int cost(Object value) {
        if(value instanceof Map<?,?> m && m.get("content") instanceof String text && m.size()==2)
            return message(text);
        return 4+count(json.writeValueAsString(value));
    }

    // Keep the current question and complete tool-call/result pairs together.
    int fitFollowup(List<Object> conversation,int historyStart,int historyCount) {
        long needed=conversation.stream().mapToLong(this::cost).sum();
        while(needed>available() && historyCount>0) {
            needed-=cost(conversation.remove(historyStart));
            needed-=cost(conversation.remove(historyStart));
            historyCount--;
        }
        if(needed>available()) throw new AssistantService.ContextOverflow();
        return historyCount;
    }

    void report(ChatAudit audit,List<Map<String,String>> messages,int used,boolean summary,boolean memory) {
        int start=summary?2:1;
        int history=0;
        for(int i=start;i<start+2*used;i++) history+=cost(messages.get(i));
        var parts=Map.of("system",cost(messages.getFirst())+3,"history",history,
                "summary",summary?cost(messages.get(1)):0,"memory",memory?cost(messages.get(messages.size()-2)):0,
                "question",cost(messages.getLast()),"tools",tools);
        audit.put("tokens",parts);
        audit.put("replyReserve",reply);
        audit.put("encoding",encoding.getName());
        audit.put("policy",policy);
    }
}

package com.housekeeper.services;

import com.housekeeper.dto.ContextPolicy;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import tools.jackson.databind.ObjectMapper;

class TokenBudgetTest {
    private final ObjectMapper json=new ObjectMapper();
    private final TokenBudget budget=new TokenBudget("gpt-5-mini",2048,true,ContextPolicy.DEFAULT,json);

    @Test void countsAndClipsByTokens() {
        String text="牛奶与鸡蛋 🥛".repeat(200);
        var clipped=budget.clip(text,45);
        assertTrue(text.startsWith(clipped));
        assertTrue(budget.count(clipped)<=45);
        assertTrue(budget.tools>0);
        assertEquals(409,budget.reply);
        assertEquals(2048-409-budget.tools-3,budget.available());
    }

    @Test void followupDropsOnlyCompleteHistoryPairs() {
        var system=Map.of("role","system","content","setup");
        var question=Map.of("role","user","content","where?");
        var call=Map.of("role","assistant","tool_calls",List.of("lookup"));
        var result=Map.of("role","tool","content","kitchen","tool_call_id","1");
        var messages=new ArrayList<Object>(List.of(system,question,
                Map.of("role","assistant","content"," old".repeat(2500)),question,call,result));
        assertEquals(0,budget.fitFollowup(messages,1,1));
        assertEquals(List.of(system,question,call,result),messages);
        messages.add(Map.of("role","tool","content"," large".repeat(3000)));
        assertThrows(AssistantService.ContextOverflow.class,()->budget.fitFollowup(messages,1,0));
    }
}

package com.housekeeper.services;

import com.housekeeper.dto.ChatInput;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** One opt-in diagnostic snapshot. Never log headers, provider bodies or reasoning fields. */
public final class ChatAudit {
    private static final Pattern SECRET = Pattern.compile(
        "(?iu)(?:bearer\\s+|sk-|(?:api[_ -]?key|password|token|secret|密码|密钥|验证码)[\\s\\x22:=：]+)[^\\s\\x22,}]+");
    private final long start = System.nanoTime();
    private final ObjectMapper json;
    private final Map<String,Object> data = new LinkedHashMap<>();
    private final List<Map<String,Object>> calls = new ArrayList<>();
    private final List<Map<String,Object>> candidates = new ArrayList<>();
    private final Map<String,String> samples=new HashMap<>();
    private String key = "";
    void sample(String session,int turn,String text) { samples.put(session+"#"+(turn+1),text); }
    Map<String,Object> testResult() {
        candidates.sort(Comparator.comparingDouble(c->-((Number)c.get("score")).doubleValue()));
        for(var item:candidates) item.put("text",samples.getOrDefault(item.get("session")+"#"+item.get("turn"),""));
        put("totalMs",elapsed());
        return data;
    }
    private int remaining = 48000;
    private String stage = "context";

    public ChatAudit(ObjectMapper json, ChatInput input) {
        this.json=json;
        data.put("inventory",Boolean.TRUE.equals(input.inventory()));
        data.put("memory",Boolean.TRUE.equals(input.memory()));
        data.put("historySent",input.history().size());
        data.put("calls",calls);
        data.put("candidates",candidates);
    }
    public static long ms(long from) { return (System.nanoTime()-from)/1_000_000; }
    public long elapsed() { return ms(start); }
    public String stage() { return stage; }
    void stage(String name) { stage=name; }
    void protect(String key) { this.key=key; }
    void put(String field,Object value) { data.put(field,value); }
    void first() { data.putIfAbsent("firstMs",elapsed()); }
    private String preview(String text,int cap) {
        if (remaining<=0) return "…";
        if (!key.isEmpty()) text=text.replace(key,"[REDACTED]");
        text=SECRET.matcher(text).replaceAll("[REDACTED]");
        int size=Math.min(Math.min(cap,remaining),text.length());
        remaining-=size;
        return size<text.length() ? text.substring(0,size)+"…" : text;
    }
    private int bytes(String value) { return value.getBytes(StandardCharsets.UTF_8).length; }
    void context(List<Map<String,String>> messages,int used,int limit,int memoryBytes,List<Object> definitions,int summaryBytes,long summaryMs) {
        put("historyUsed",used);
        put("limit",limit);
        int historyBytes=0;
        int offset=summaryBytes>0?1:0;
        for(int i=1+offset;i<=used*2+offset;i++) historyBytes+=bytes(messages.get(i).get("content"));
        put("bytes",Map.of("system",bytes(messages.getFirst().get("content")),"history",historyBytes,
                "summary",summaryBytes,"memory",memoryBytes,"question",bytes(messages.getLast().get("content")),
                "tools",definitions.isEmpty()?0:json.writeValueAsBytes(definitions).length));
        put("assemblyMs",Math.max(0,elapsed()-summaryMs));
    }
    void candidate(String session,int turn,double score,String reason) {
        candidates.add(new LinkedHashMap<>(Map.of("session",session,"turn",turn+1,"score",score,"reason",reason)));
    }
    void model(int round,String model,long from,JsonNode reply,AssistantService.Usage usage,int bytes) {
        var entry=new LinkedHashMap<String,Object>();
        entry.put("round",round);
        entry.put("kind","chat");
        entry.put("model",model);
        entry.put("ms",ms(from));
        entry.put("usage",usage);
        entry.put("requestBytes",bytes);
        entry.put("output",preview(reply.path("content").asString(""),4096));
        calls.add(entry);
    }
    void tool(int round,long from,String name,String args,String result) {
        calls.add(Map.of("round",round,"kind",name,"ms",ms(from),"args",preview(args,1200),
                "output",preview(result,2400)));
    }
    Map<String,Object> finish(Map<String,Object> payload,AssistantService.Usage usage) {
        put("totalMs",elapsed());
        put("usage",usage);
        // Whitelist request fields. Include the last round's tool exchange, never provider metadata.
        var messages=new ArrayList<Object>();
        var list=(List<?>)payload.get("messages");
        for(int i=list.size()-1;i>=0 && remaining>0;i--) {
            JsonNode node=json.valueToTree(list.get(i));
            var msg=new LinkedHashMap<String,Object>();
            msg.put("role",node.path("role").asString(""));
            msg.put("content",preview(node.path("content").asString(""),6000));
            if(node.hasNonNull("tool_calls")) msg.put("toolCalls",preview(node.get("tool_calls").toString(),2400));
            if(node.hasNonNull("tool_call_id")) msg.put("toolId",preview(node.get("tool_call_id").asString(""),128));
            messages.add(msg);
        }
        Collections.reverse(messages);
        put("messages",messages);
        put("omitted",list.size()-messages.size());
        if(payload.containsKey("tools")) put("tools",payload.get("tools"));
        if(payload.containsKey("temperature")) put("temperature",payload.get("temperature"));
        return data;
    }
}

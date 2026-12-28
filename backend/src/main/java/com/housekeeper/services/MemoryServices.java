package com.housekeeper.services;

import com.housekeeper.dto.MemoryInput;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.*;

@Service
public class MemoryServices {
    public record View(String type,String url,String model,boolean hasKey) {}
    public record Probe(List<String> models,int dimensions,long ms) {}
    record Target(String type,String url,String model,String secret,String version) {
        boolean compatible() { return type.equals("openai"); }
        String identity() { return type+"|"+url+"|"+model; }
        @Override public String toString() { return identity(); }
    }
    private final JdbcTemplate db;
    private final ConfigCipher cipher;
    private final ObjectMapper json;
    private final TaskModels tasks;
    private final Map<String,String> defaults;
    private final Map<String,List<String>> bases;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public MemoryServices(JdbcTemplate db,ConfigCipher cipher,ObjectMapper json,TaskModels tasks,
            @Value("${HK_FACT_URL:http://127.0.0.1:11434/api/chat}") String fact,
            @Value("${HK_EMBED_URL:http://127.0.0.1:11434/api/embed}") String embed,
            @Value("${HK_MEMORY_BASES:}") String extra) {
        this.db=db;
        this.cipher=cipher;
        this.json=json;
        this.tasks=tasks;
        defaults=Map.of("fact",fact,"embed",embed);
        var allowed=new LinkedHashSet<String>();
        for(String base:extra.split(",")) if(!base.isBlank()) allowed.add(base.strip().replaceAll("/+$",""));
        var chat=new LinkedHashSet<String>();
        var vector=new LinkedHashSet<String>();
        if(fact.endsWith("/api/chat")) chat.add(fact.substring(0,fact.length()-9));
        if(embed.endsWith("/api/embed")) vector.add(embed.substring(0,embed.length()-10));
        chat.addAll(allowed);
        vector.addAll(allowed);
        chat.add("https://api.openai.com/v1");
        vector.add("https://api.openai.com/v1");
        bases=Map.of("fact",List.copyOf(chat),"embed",List.copyOf(vector));
    }

    public Map<String,List<String>> allowed() { return bases; }

    private Target stored(long owner,String provider,String kind) {
        return db.query("""
                SELECT protocol,base_url,model,secret,route_id FROM assistant_memory_services
                WHERE user_id=? AND provider=? AND task_kind=?
                """,(r,n)->new Target(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5)),
                owner,provider,kind).stream().findFirst().orElse(null);
    }

    public Map<String,View> views(long owner,String provider) {
        var result=new HashMap<String,View>();
        for(String kind:defaults.keySet()) {
            var t=stored(owner,provider,kind);
            if(t!=null) result.put(kind,new View(t.type(),t.url(),t.model(),t.secret()!=null));
        }
        return result;
    }

    private String scope(String provider,String kind,String type,String base) {
        return "memory|"+provider+"|"+kind+"|"+type+"|"+base;
    }

    private void validate(String kind,String type,String url) {
        if(!defaults.containsKey(kind) || !Set.of("ollama","openai").contains(type)
                || url.length()>512 || !bases.get(kind).contains(url)) throw new ModelCatalog.InvalidModel();
        URI uri=URI.create(url);
        if(!Set.of("http","https").contains(uri.getScheme()) || uri.getHost()==null
                || uri.getRawQuery()!=null || uri.getRawFragment()!=null || uri.getUserInfo()!=null)
            throw new ModelCatalog.InvalidModel();
    }

    private Target prepare(long owner,String provider,String kind,MemoryInput input,boolean listing) {
        String url=input.url().strip().replaceAll("/+$","");
        validate(kind,input.type(),url);
        if(!listing && input.model().isBlank()) throw new ModelCatalog.InvalidModel();
        Target old=stored(owner,provider,kind);
        boolean same=old!=null && old.type().equals(input.type()) && old.url().equals(url);
        String secret=same && !input.clearKey()?old.secret():null;
        if(input.key()!=null && !input.key().isEmpty() && !input.clearKey()) {
            if(!url.startsWith("https://")) throw new ModelCatalog.InvalidModel();
            secret=cipher.encrypt(owner,scope(provider,kind,input.type(),url),input.key());
        }
        String model=input.model().strip();
        String version=same && old.model().equals(model) && Objects.equals(secret,old.secret())
                ? old.version():UUID.randomUUID().toString();
        return new Target(input.type(),url,model,secret,version);
    }

    void save(long owner,String provider,Map<String,MemoryInput> inputs) {
        if(inputs==null) return;
        for(var entry:inputs.entrySet()) {
            String kind=entry.getKey();
            if(!defaults.containsKey(kind)) throw new ModelCatalog.InvalidModel();
            MemoryInput input=entry.getValue();
            Target t=input.type().equals("default")?null:prepare(owner,provider,kind,input,false);
            db.update("DELETE FROM assistant_memory_services WHERE user_id=? AND provider=? AND task_kind=?",owner,provider,kind);
            if(t!=null) db.update("""
                    INSERT INTO assistant_memory_services(user_id,provider,task_kind,protocol,base_url,model,secret,route_id)
                    VALUES(?,?,?,?,?,?,?,?)
                    """,owner,provider,kind,t.type(),t.url(),t.model(),t.secret(),t.version());
        }
    }

    Target target(long owner,String provider,String kind) {
        Target t=stored(owner,provider,kind);
        if(t==null) return fallback(owner,provider,kind);
        validate(kind,t.type(),t.url());
        return t;
    }

    Target fallback(long owner,String provider,String kind) {
        return new Target("default",defaults.get(kind),kind.equals("fact")?tasks.localFact:tasks.embedding(owner,provider),null,"");
    }

    private JsonNode call(long owner,String provider,String kind,Target t,Object body) throws Exception {
        String url=t.url();
        if(!t.type().equals("default")) {
            validate(kind,t.type(),url);
            url+=body==null ? (t.compatible()?"/models":"/api/tags") :
                    kind.equals("fact") ? (t.compatible()?"/chat/completions":"/api/chat") :
                    (t.compatible()?"/embeddings":"/api/embed");
        }
        var builder=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(kind.equals("fact")?60:25));
        if(t.secret()!=null) builder.header("Authorization","Bearer "+cipher.decrypt(owner,
                scope(provider,kind,t.type(),t.url()),t.secret()));
        if(body!=null) builder.header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        var response=client.send(builder.build(),HttpResponse.BodyHandlers.ofByteArray());
        if(response.statusCode()!=200 || response.body().length>16000000) throw new IOException();
        return json.readTree(response.body());
    }

    JsonNode fact(long owner,String provider,Target t,String prompt,String text) throws Exception {
        Map<String,Object> body=new HashMap<>();
        body.put("model",t.model());
        body.put("stream",false);
        if(!t.compatible()) {
            body.put("think",false);
            body.put("format","json");
            body.put("options",Map.of("temperature",0,"num_predict",220));
        }
        body.put("messages",List.of(Map.of("role","system","content",prompt),Map.of("role","user","content",text)));
        var response=call(owner,provider,"fact",t,body);
        String content=response.at(t.compatible()?"/choices/0/message/content":"/message/content").asString("").strip();
        if(content.startsWith("```") && content.endsWith("```") && content.contains("\n"))
            content=content.substring(content.indexOf('\n')+1,content.length()-3).strip();
        var result=json.readTree(content);
        if(!result.isObject() || !result.path("category").isString()) throw new IOException();
        return result;
    }

    List<String> embed(long owner,String provider,Target t,List<String> texts) throws Exception {
        var response=call(owner,provider,"embed",t,Map.of("model",t.model(),"input",texts));
        var rows=response.path(t.compatible()?"data":"embeddings");
        if(!rows.isArray() || rows.size()!=texts.size()) throw new IOException();
        var vectors=new String[texts.size()];
        int dimension=0,position=0;
        for(var row:rows) {
            int index=t.compatible()?row.path("index").asInt(-1):position++;
            var values=t.compatible()?row.path("embedding"):row;
            if(index<0 || index>=vectors.length || vectors[index]!=null || !values.isArray() || values.isEmpty()
                    || values.size()>8192 || (dimension>0 && dimension!=values.size())) throw new IOException();
            dimension=values.size();
            double norm=0;
            for(var v:values) {
                if(!v.isNumber()) throw new IOException();
                norm+=v.asDouble()*v.asDouble();
            }
            if(!Double.isFinite(norm) || norm<=0) throw new IOException();
            vectors[index]=json.writeValueAsString(values);
        }
        return List.of(vectors);
    }

    public Probe probe(long owner,String provider,String kind,MemoryInput input,boolean listing) {
        long start=System.nanoTime();
        if(!defaults.containsKey(kind)) throw new ModelCatalog.InvalidModel();
        Target t=input.type().equals("default")?fallback(owner,provider,kind):prepare(owner,provider,kind,input,listing);
        if (t.type().equals("default")) {
            if (listing) throw new ModelCatalog.InvalidModel();
            if (kind.equals("embed") && !input.model().isBlank()) {
                if (!tasks.embeddings.contains(input.model())) throw new ModelCatalog.InvalidModel();
                t=new Target("default",t.url(),input.model(),null,"");
            }
        }
        try {
            var names=new ArrayList<String>();
            int dim=0;
            if(listing) {
                var rows=call(owner,provider,kind,t,null).path(t.compatible()?"data":"models");
                if(!rows.isArray()) throw new IOException();
                for(var row:rows) {
                    String name=row.path(t.compatible()?"id":"name").asString("");
                    if(!name.isBlank() && name.length()<=128 && names.size()<500) names.add(name);
                }
            } else if(kind.equals("embed")) {
                dim=json.readTree(embed(owner,provider,t,List.of("test")).getFirst()).size();
            } else {
                fact(owner,provider,t,"Return exactly this JSON object: {\"category\":\"skip\"}","test");
            }
            return new Probe(names,dim,ChatAudit.ms(start));
        } catch(Exception e) {
            if(e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new AssistantService.ProviderFailure();
        }
    }
}

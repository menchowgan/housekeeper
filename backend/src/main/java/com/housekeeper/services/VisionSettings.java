package com.housekeeper.services;

import com.housekeeper.dto.ScanInput;
import com.housekeeper.mappers.ConfigMapper;
import com.housekeeper.services.ModelCatalog.Provider;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VisionSettings {
    public enum Mode { FOLLOW, PROFILE, OPENAI, OLLAMA }
    public record Input(@NotNull Mode mode, @NotNull @Size(max=512) String destination,
                        @NotNull @Size(max=128) String model,
                        @Pattern(regexp="[!-~]*") @Size(max=1024) String key, Boolean clearKey,
                        @NotNull @PositiveOrZero Long revision) {
        @Override public String toString() { return "VisionInput[redacted]"; }
    }
    private record Saved(Mode mode,String destination,String model,String secret,long revision) {
        @Override public String toString() { return "VisionSettings[redacted]"; }
    }
    public record View(Mode mode,String destination,String model,boolean hasKey,long revision,
                       String provider,String host,boolean ready,boolean supported,List<String> bases) {}
    private record Route(Provider provider,String model,String key,boolean ollama,boolean supported,boolean ready) {
        @Override public String toString() { return "VisionRoute[redacted]"; }
    }

    private final JdbcTemplate db;
    private final ConfigMapper configs;
    private final ConfigCipher cipher;
    private final ModelCatalog catalog;
    private final AssistantService assistant;
    private final List<String> bases;

    public VisionSettings(JdbcTemplate db,ConfigMapper configs,ConfigCipher cipher,ModelCatalog catalog,
            AssistantService assistant,@Value("${HK_VISION_BASES:}") String extra,
            @Value("${HK_FACT_URL:http://127.0.0.1:11434/api/chat}") String fact) {
        this.db=db;
        this.configs=configs;
        this.cipher=cipher;
        this.catalog=catalog;
        this.assistant=assistant;
        var addresses=new LinkedHashSet<String>();
        if(fact.endsWith("/api/chat")) addresses.add(fact.substring(0,fact.length()-9));
        for(var p:catalog.providers()) {
            String url=p.endpoint().toString();
            if(url.endsWith("/chat/completions")) addresses.add(url.substring(0,url.length()-17));
        }
        for(String base:extra.split(",")) if(!base.isBlank()) addresses.add(base.strip().replaceAll("/+$",""));
        bases=List.copyOf(addresses);
    }

    private Saved stored(long owner) {
        return db.query("""
            SELECT protocol,destination,model,secret,revision FROM assistant_vision WHERE user_id=?
            """,(r,n)->new Saved(Mode.valueOf(r.getString(1)),r.getString(2),r.getString(3),
                r.getString(4),r.getLong(5)),owner).stream().findFirst()
            .orElse(new Saved(Mode.FOLLOW,"","",null,0));
    }

    private String scope(Mode mode,String base) { return "vision|"+mode+"|"+base; }

    private void validate(String url) {
        if(!bases.contains(url)) throw new ModelCatalog.InvalidModel();
        URI uri=URI.create(url);
        if(!Set.of("https","http").contains(uri.getScheme()) || uri.getHost()==null ||
                uri.getUserInfo()!=null || uri.getRawQuery()!=null || uri.getRawFragment()!=null)
            throw new ModelCatalog.InvalidModel();
    }

    private Saved prepare(long owner,Input input) {
        return prepare(owner,input,false);
    }

    private Saved prepare(long owner,Input input,boolean listing) {
        var old=stored(owner);
        if(input.revision()!=old.revision()) throw new AssistantService.SelectionChanged();
        var mode=input.mode();
        if(mode==Mode.FOLLOW) return new Saved(mode,"","",null,old.revision()+1);
        String dest=input.destination().strip().replaceAll("/+$","");
        String model=input.model().strip();
        if(!listing && model.isBlank()) throw new ModelCatalog.InvalidModel();
        if(mode==Mode.PROFILE) {
            catalog.require(dest,model);
            return new Saved(mode,dest,model,null,old.revision()+1);
        }
        validate(dest);
        String secret=old.mode()==mode && old.destination().equals(dest) && !Boolean.TRUE.equals(input.clearKey())?old.secret():null;
        if(!Boolean.TRUE.equals(input.clearKey()) && input.key()!=null && !input.key().isEmpty()) {
            if(!dest.startsWith("https://")) throw new ModelCatalog.InvalidModel();
            secret=cipher.encrypt(owner,scope(mode,dest),input.key());
        }
        return new Saved(mode,dest,model,secret,old.revision()+1);
    }

    private Route resolve(long owner,Saved saved) {
        Provider provider;
        String model=saved.model(), key=null;
        boolean local=saved.mode()==Mode.OLLAMA;
        boolean profile=saved.mode()==Mode.FOLLOW || saved.mode()==Mode.PROFILE;
        if(profile) {
            var config=ResourceNotFoundException.required(configs.find(owner));
            var profiles=configs.profiles(owner);
            var chosen=saved.mode()==Mode.FOLLOW ? assistant.selected(config,profiles)
                : assistant.profile(catalog.require(saved.destination(),model),config,profiles);
            if(saved.mode()==Mode.FOLLOW) model=chosen.model();
            provider=catalog.require(chosen.provider(),model);
            if(chosen.apiKey()!=null) key=assistant.readKey(owner,provider,chosen);
        } else {
            validate(saved.destination());
            URI url=URI.create(saved.destination()+(local?"/api/chat":"/chat/completions"));
            provider=new Provider(local?"vision-ollama":"vision-openai",url,List.of(model));
            if(saved.secret()!=null) key=cipher.decrypt(owner,scope(saved.mode(),saved.destination()),saved.secret());
        }
        boolean deepseek="api.deepseek.com".equalsIgnoreCase(provider.endpoint().getHost());
        boolean supported=!(deepseek && model.equalsIgnoreCase("deepseek-v4-pro"));
        boolean needsKey=profile || catalog.providers().stream().anyMatch(p->p.endpoint().equals(provider.endpoint()));
        return new Route(provider,model,key,local,supported,supported && (!needsKey || key!=null));
    }

    public View get(long owner) {
        var saved=stored(owner);
        // An address removed at deployment must not lock the owner out of the editor.
        if((saved.mode()==Mode.OLLAMA || saved.mode()==Mode.OPENAI) && !bases.contains(saved.destination()))
            return new View(saved.mode(),saved.destination(),saved.model(),saved.secret()!=null,saved.revision(),
                "",saved.destination(),false,false,bases);
        var route=resolve(owner,saved);
        return new View(saved.mode(),saved.destination(),route.model(),saved.secret()!=null,saved.revision(),
            route.provider().id(),route.provider().endpoint().getHost(),route.ready(),route.supported(),bases);
    }

    @Transactional
    public View save(long owner,Input input) {
        ResourceNotFoundException.required(configs.lock(owner));
        var s=prepare(owner,input);
        if(s.mode()!=Mode.FOLLOW) check(resolve(owner,s));
        db.update("""
            INSERT INTO assistant_vision(user_id,revision,protocol,destination,model,secret) VALUES(?,?,?,?,?,?)
            ON DUPLICATE KEY UPDATE revision=VALUES(revision),protocol=VALUES(protocol),
            destination=VALUES(destination),model=VALUES(model),secret=VALUES(secret)
            """,owner,s.revision(),s.mode().name(),s.destination(),s.model(),s.secret());
        return get(owner);
    }

    private final java.util.concurrent.Semaphore listings=new java.util.concurrent.Semaphore(4);

    public List<String> models(long owner,Input input) {
        if(input.mode()!=Mode.OPENAI && input.mode()!=Mode.OLLAMA) throw new ModelCatalog.InvalidModel();
        if(!listings.tryAcquire()) throw new AssistantService.ProviderLimit();
        try {
            var draft=prepare(owner,input,true);
            var route=resolve(owner,draft);
            var url=URI.create(draft.destination()+(route.ollama()?"/api/tags":"/models"));
            var rows=assistant.listVisionModels(url,route.key()).path(route.ollama()?"models":"data");
            if(!rows.isArray()) throw new AssistantService.ProviderFailure();
            var names=new TreeSet<String>();
            for(var row:rows) {
                String name=row.path(route.ollama()?"name":"id").asString("").strip();
                if(name.isEmpty() || name.length()>128 || name.chars().anyMatch(Character::isISOControl)) continue;
                if("api.deepseek.com".equalsIgnoreCase(url.getHost()) && "deepseek-v4-pro".equalsIgnoreCase(name)) continue;
                names.add(name);
                if(names.size()>=500) break;
            }
            return List.copyOf(names);
        } finally { listings.release(); }
    }

    private void check(Route route) {
        if(!route.supported()) throw new ModelCatalog.InvalidModel();
        if(!route.ready()) throw new AssistantService.MissingKey();
    }

    String invoke(long owner,ScanInput scan,Input probe,String prompt,String image) {
        var saved=probe==null ? stored(owner) : prepare(owner,probe);
        var route=resolve(owner,saved);
        if(scan!=null && (!scan.provider().equals(route.provider().id()) || !scan.model().equals(route.model())
                || (scan.revision()==null ? saved.revision()!=0 : scan.revision()!=saved.revision())))
            throw new AssistantService.SelectionChanged();
        check(route);
        return assistant.visionRequest(route.provider(),route.model(),route.key(),route.ollama(),prompt,image);
    }
}

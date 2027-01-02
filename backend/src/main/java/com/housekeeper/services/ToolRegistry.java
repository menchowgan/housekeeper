package com.housekeeper.services;

import com.housekeeper.dto.ChatInput.Scope;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

/** The definitions measured by TokenBudget are the exact allow-list for this request. */
@Service
public class ToolRegistry {
    public record Context(long owner,Scope scope,Map<String,Integer> options,ObjectMapper json) {}
    public record Result(Object value,List<?> locations) {
        public Result(Object value) { this(value,List.of()); }
    }
    @FunctionalInterface
    private interface Handler {
        Result execute(Context context,String arguments,Map<Long,InventoryTools.Row> seen);
    }
    private record Binding(Object definition,ServerPlugin.Tool plugin,boolean terminal,Handler handler) {}
    private final Map<String,Binding> bindings=new LinkedHashMap<>();
    private final List<ServerPlugin.Tool> extensions;
    private final PluginRegistry plugins;
    private final ObjectMapper json;
    private final ServerPlugin.Tool scoped;
    @org.springframework.beans.factory.annotation.Autowired
    private FamilyService families;
    @org.springframework.beans.factory.annotation.Autowired
    private CurrentAccount account;

    private long inventoryKey(long actor) {
        if (families==null) return actor;
        var current=families.scope(actor);
        if (!current.equals(account.home())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return current.id();
    }

    public ToolRegistry(List<ServerPlugin.Tool> tools,PluginRegistry plugins,InventoryTools inventory,ObjectMapper json) {
        this.plugins=plugins;
        this.json=json;
        extensions=tools.stream().sorted(Comparator.comparing(ServerPlugin::id)).toList();
        register(InventoryTools.SEARCH,null,false,(ctx,args,seen)->new Result(
                inventory.read(inventoryKey(ctx.owner()),json.readValue(args,InventoryTools.Query.class),seen,ctx.scope())));
        register(InventoryTools.PROPOSE,null,true,(ctx,args,seen)->new Result(
                inventory.propose(json.readValue(args,InventoryTools.Change.class),seen)));
        ServerPlugin.Tool handler=null;
        for(var tool:extensions) {
            if(tool.definitions().isEmpty()) throw new IllegalStateException("Missing tool: "+tool.id());
            for(var def:tool.definitions()) {
                String name=json.valueToTree(def).at("/function/name").asString("");
                register(def,tool,false,(ctx,args,seen)->tool.execute(name,args,ctx));
            }
            if(tool.handlesScope()) {
                if(handler!=null) throw new IllegalStateException("Duplicate scope provider");
                handler=tool;
            }
        }
        scoped=handler;
    }

    private void register(Object def,ServerPlugin.Tool plugin,boolean terminal,Handler handler) {
        var tree=json.valueToTree(def);
        String name=tree.at("/function/name").asString("");
        if(!"function".equals(tree.path("type").asString("")) || !name.matches("[a-zA-Z_][a-zA-Z0-9_-]{0,63}")
                || !"object".equals(tree.at("/function/parameters/type").asString(""))
                || bindings.putIfAbsent(name,new Binding(def,plugin,terminal,handler))!=null)
            throw new IllegalStateException("Invalid or duplicate tool: "+name);
    }

    List<Object> definitions(long owner,boolean allowed) {
        if(!allowed) return List.of();
        var states=plugins.load(owner);
        boolean guest=account!=null && account.home()!=null && account.home().role()==FamilyService.Role.GUEST;
        return bindings.values().stream().filter(b->!guest || !b.terminal()).filter(b->b.plugin()==null || states.get(b.plugin().id()).enabled())
                .map(Binding::definition).toList();
    }

    ServerPlugin.InventoryPrompt.Context inventoryPrompt(long actor,com.housekeeper.dto.ChatInput input) {
        if (!Boolean.TRUE.equals(input.inventory())) return null;
        var plugin=plugins.matchingPrompt(actor,input.question());
        if (plugin==null) return null;
        if (input.scope()!=null) scopePrompt(actor,input.scope(),definitions(actor,true));
        return plugin.prompt(inventoryKey(actor),input.scope(),json);
    }

    String instructions(List<Object> definitions) {
        var result=new StringBuilder();
        for(var plugin:extensions) {
            if(definitions.containsAll(plugin.definitions()) && !plugin.instructions().isBlank())
                result.append('\n').append(plugin.instructions());
        }
        return result.toString();
    }

    String scopePrompt(long owner,Scope scope,List<Object> definitions) {
        if(scope==null) return "";
        if(scoped!=null && definitions.containsAll(scoped.definitions())
                && plugins.load(owner).get(scoped.id()).enabled()) {
            inventoryKey(owner);
            var text=scoped.scopePrompt(owner,scope,json);
            if(text!=null) return text;
        }
        throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
    }

    boolean terminal(String name) { return bindings.containsKey(name) && bindings.get(name).terminal(); }

    Result execute(long owner, Scope scope,List<Object> definitions,String name,String args,
                   Map<Long,InventoryTools.Row> seen) {
        var binding=bindings.get(name);
        if(binding==null || !definitions.contains(binding.definition())) throw new AssistantService.ProviderFailure();
        var plugin=binding.plugin();
        Map<String,Integer> options=Map.of();
        if(plugin!=null || scope!=null) {
            var states=plugins.load(owner);
            if(scope!=null && (scoped==null || !states.get(scoped.id()).enabled()))
                throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
            if(plugin!=null) {
                var state=states.get(plugin.id());
                if(!state.enabled()) throw new AssistantService.ProviderFailure();
                options=state.options();
            }
        }
        long key=plugin instanceof SpacePlugin ? inventoryKey(owner) : owner;
        return binding.handler().execute(new Context(key,scope,options,json),args,seen);
    }
}

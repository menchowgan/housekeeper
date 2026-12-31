package com.housekeeper.services;

import java.util.Collection;
import static com.housekeeper.services.PluginEvent.Kind;

// Synchronous, within the writer's transaction. Personal event queues never receive family data.
public interface FamilyPlugin {
    enum Location { PLAN, FURNITURE, ROOM }
    Runnable beforeRelocation(Location source, Collection<Long> ids);
    void added(Kind kind, Collection<Long> ids);
    Runnable beforeChange(Kind kind, Collection<Long> ids);
}

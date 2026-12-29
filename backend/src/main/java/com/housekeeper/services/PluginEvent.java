package com.housekeeper.services;

public record PluginEvent(long owner, Kind kind, int count) {
    public enum Topic { STOCK, ROOMS, REMINDERS, ASSISTANT }

    public enum Kind {
        ITEM_ADDED(Topic.STOCK), ITEM_UPDATED(Topic.STOCK), ITEM_REMOVED(Topic.STOCK),
        ITEM_MOVED(Topic.STOCK), ROOM_ADDED(Topic.ROOMS), ROOM_UPDATED(Topic.ROOMS),
        ROOM_REMOVED(Topic.ROOMS), REMINDER_CREATED(Topic.REMINDERS),
        REMINDER_COMPLETED(Topic.REMINDERS), REPLY_COMPLETED(Topic.ASSISTANT);

        public final Topic topic;
        Kind(Topic topic) { this.topic = topic; }
    }
}

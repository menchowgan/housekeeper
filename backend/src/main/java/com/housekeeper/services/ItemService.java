package com.housekeeper.services;

import static com.housekeeper.services.PluginEvent.Kind.*;
import static com.housekeeper.services.ResourceNotFoundException.required;

import com.housekeeper.dto.ItemInput;
import com.housekeeper.dto.StockEntry;
import com.housekeeper.model.Item;
import com.housekeeper.model.Assignment;
import com.housekeeper.mappers.GeneratedKey;
import com.housekeeper.mappers.ItemMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ItemService {
    private final PluginEvents events;
    private final CurrentAccount account;
    private final ItemMapper mapper;
    private final RoomService rooms;
    private final FloorPlanService plans;

    public ItemService(CurrentAccount account, ItemMapper mapper, RoomService rooms, FloorPlanService plans, PluginEvents events) {
        this.events = events;
        this.account = account;
        this.mapper = mapper;
        this.rooms = rooms;
        this.plans = plans;
    }

    public List<Item> items(Long roomId, Long furnitureId) {
        return mapper.items(account.familyId(), roomId, furnitureId);
    }
    public Item item(long id) { return required(mapper.item(account.familyId(), id)); }

    public Item createItem(ItemInput input) {
        Item saved = insert(input);
        events.added(ITEM_ADDED, List.of(saved.id()));
        events.emit(ITEM_ADDED, 1);
        return saved;
    }

    private Item insert(ItemInput input) {
        GeneratedKey key = new GeneratedKey();
        mapper.createItem(account.familyId(), input, key);
        locate(key.id, input);
        return item(key.id);
    }

    public List<Item> createBatch(List<StockEntry> entries) {
        var roomIds=new java.util.TreeSet<Long>();
        var furnitureIds=new java.util.TreeSet<Long>();
        for (var entry:entries) {
            if(entry.roomId()!=null) roomIds.add(entry.roomId());
            if (entry.furnitureId()!=null) furnitureIds.add(entry.furnitureId());
        }
        var furniture=plans.lockFurniture(furnitureIds);
        if (!roomIds.isEmpty() && mapper.lockRooms(account.familyId(),roomIds).size()!=roomIds.size()) throw new ResourceNotFoundException();
        var rows=new java.util.ArrayList<ItemMapper.BatchRow>();
        for (var entry:entries) {
            var place=furniture.get(entry.furnitureId());
            if (place!=null && place.roomId()!=null && !place.roomId().equals(entry.roomId()))
                throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT,"Furniture location changed");
            rows.add(new ItemMapper.BatchRow(entry.input()));
        }
        mapper.insertLocated(account.familyId(),rows);
        var saved=mapper.inserted(account.familyId(),rows);
        if (saved.size()!=rows.size()) throw new IllegalStateException("Missing batch items");
        events.added(ITEM_ADDED, saved.stream().map(Item::id).toList());
        events.emit(ITEM_ADDED,saved.size());
        return saved;
    }

    private void lockVersion(long id,Long expected) {
        long version=required(mapper.lockItem(account.familyId(),id));
        if (expected!=null && version!=expected)
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"Stock changed");
    }

    public void increment(long id,int delta) {
        lockVersion(id,null);
        var finish=events.beforeChange(ITEM_UPDATED,List.of(id));
        if (delta==0 || mapper.increment(account.familyId(),id,delta)!=1)
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"Invalid quantity");
        finish.run();
        events.emit(ITEM_UPDATED,1);
    }

    public void adjust(long id, com.housekeeper.dto.StockAdjustment input) {
        lockVersion(id,input.version());
        var finish=events.beforeChange(ITEM_UPDATED, List.of(id));
        var current=item(id);
        if (!current.name().equals(input.name()) || current.quantity()!=input.previousQuantity()
                || !java.util.Objects.equals(current.expiresOn(),input.previousExpiry())
                || !java.util.Objects.equals(current.roomId(),input.roomId())
                || !java.util.Objects.equals(current.furnitureId(),input.furnitureId()))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT,"Stock changed");
        if (input.quantity()==0) {
            deleteItem(id);
            return;
        }
        mapper.updateItem(account.familyId(),id,new ItemInput(current.name(),current.description(),
                current.imageUrl(),input.quantity(),input.expiresOn(),current.roomId(),current.furnitureId()));
        finish.run();
        events.emit(ITEM_UPDATED, 1);
    }

    public Item updateItem(long id, ItemInput input) {
        lockVersion(id,input.version());
        if (input.version()==null)
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"Version required");
        var finish=events.beforeChange(ITEM_UPDATED, List.of(id));
        mapper.updateItem(account.familyId(), id, input);
        mapper.releaseItem(id);
        locate(id, input);
        finish.run();
        events.emit(ITEM_UPDATED, 1);
        return item(id);
    }

    private void locate(long id, ItemInput input) {
        Long room = input.roomId();
        if (input.furnitureId() != null) {
            Long parent = plans.furnitureRoom(input.furnitureId());
            if (parent != null) room = parent;
            mapper.storeIn(id, input.furnitureId());
        }
        if (room == null) mapper.unassign(id);
        else setRoom(id, room);
    }

    public void deleteMany(java.util.Set<Long> ids) {
        var finish=events.beforeChange(ITEM_REMOVED, ids);
        // Roll back the whole batch if any record is missing or belongs to another account.
        if (mapper.deleteMany(account.familyId(), ids) != ids.size()) throw new ResourceNotFoundException();
        finish.run();
        events.emit(ITEM_REMOVED, ids.size());
    }

    public void deleteChecked(long id,Long version) {
        lockVersion(id,version);
        deleteItem(id);
    }

    public void deleteItem(long id) {
        var finish=events.beforeChange(ITEM_REMOVED, List.of(id));
        if (mapper.deleteItem(account.familyId(), id) == 0) throw new ResourceNotFoundException();
        finish.run();
        events.emit(ITEM_REMOVED, 1);
    }

    public Assignment assignment(long id) {
        item(id);
        return required(mapper.assignment(id));
    }

    public Assignment assign(long id, long roomId) {
        lockVersion(id,null);
        var finish=events.beforeChange(ITEM_MOVED, List.of(id));
        mapper.bump(account.familyId(),id);
        if (!java.util.Objects.equals(item(id).roomId(), roomId)) mapper.releaseItem(id);
        Assignment result = setRoom(id, roomId);
        finish.run();
        events.emit(ITEM_MOVED, 1);
        return result;
    }

    private Assignment setRoom(long id, long roomId) {
        rooms.room(roomId);
        if (mapper.assignment(id) == null) mapper.assign(id, roomId);
        else mapper.move(id, roomId);
        return assignment(id);
    }

    public void unassign(long id) {
        lockVersion(id,null);
        var finish=events.beforeChange(ITEM_MOVED, List.of(id));
        mapper.bump(account.familyId(),id);
        mapper.releaseItem(id);
        if (mapper.unassign(id) == 0) throw new ResourceNotFoundException();
        finish.run();
        events.emit(ITEM_MOVED, 1);
    }
}

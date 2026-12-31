package com.housekeeper.services;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

// Short-lived, single-use relay for the two authenticated devices. Never persist pictures.
@Service
public class PhotoTransfer {
    private record Slot(UUID ticket,long family,long expires,String image) {}
    private final Map<Long,Slot> slots=new HashMap<>();
    private final CurrentAccount account;

    public PhotoTransfer(CurrentAccount account) { this.account=account; }

    private long actor() {
        if(account.home().role()==FamilyService.Role.GUEST)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return account.id();
    }

    @Scheduled(fixedDelay=15000)
    public synchronized void expire() {
        long now=System.nanoTime();
        slots.values().removeIf(slot->now-slot.expires()>=0);
    }

    public synchronized UUID start() {
        long user=actor();
        expire();
        if(!slots.containsKey(user) && slots.size()>=8)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        var ticket=UUID.randomUUID();
        slots.put(user,new Slot(ticket,account.familyId(),System.nanoTime()+180_000_000_000L,null));
        return ticket;
    }

    private Slot current(UUID ticket) {
        var slot=slots.get(actor());
        if(slot==null || slot.family()!=account.familyId() || !slot.ticket().equals(ticket)
                || System.nanoTime()-slot.expires()>=0)
            throw new ResponseStatusException(HttpStatus.GONE);
        return slot;
    }

    public synchronized void upload(UUID ticket,String image) {
        var slot=current(ticket);
        if(slot.image()!=null) throw new ResponseStatusException(HttpStatus.GONE);
        if(!image.startsWith("/9j/")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        slots.put(account.id(),new Slot(ticket,slot.family(),slot.expires(),image));
    }

    public synchronized String receive(UUID ticket,boolean cancel) {
        var slot=current(ticket);
        if(cancel || slot.image()!=null) slots.remove(account.id());
        return cancel ? null : slot.image();
    }
}

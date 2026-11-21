package com.mojang.authlib;

import java.util.UUID;

/**
 * The small profile type Fabric API's message events name in their signatures. FerroLoom never
 * passes a sender today (the engine hook carries a UUID, not a profile), so this is a data holder
 * with the surface a listener may read; properties and other authlib types are not modelled.
 */
public class GameProfile {
    private UUID id;
    private String name;

    public GameProfile() {
    }

    public GameProfile(UUID id, String name) {
        this.id = id;
        this.name = name;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUuid() {
        return id;
    }

    public String getName() {
        return name;
    }

    public boolean isComplete() {
        return id != null && name != null && !name.isEmpty();
    }

    @Override
    public String toString() {
        return "GameProfile[id=" + id + ",name=" + name + "]";
    }
}
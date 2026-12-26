package com.turontechnologies.tmedicals.modules.staff.entity;

import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import com.turontechnologies.tmedicals.security.Module;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import java.util.EnumMap;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A hospital role: a permission level for each module. The locked Global Admin role can't change. */
@Entity
@Table(name = "role")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Role extends StringIdEntity {

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private String hospitalId;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(nullable = false)
    private boolean locked;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "role_perm", joinColumns = @JoinColumn(name = "role_id"))
    @MapKeyColumn(name = "module")
    @Column(name = "level", nullable = false)
    private Map<Module, Integer> perms = new EnumMap<>(Module.class);

    public Role(
            String id, String hospitalId, String name, String description, boolean locked, Map<Module, Integer> perms) {
        setId(id);
        this.hospitalId = hospitalId;
        this.name = name;
        this.description = description;
        this.locked = locked;
        this.perms.putAll(perms);
    }

    public void rename(String name, String description) {
        this.name = name;
        this.description = description;
    }

    /** Every module gets a level; missing ones mean 0. */
    public void setPerms(java.util.Map<Module, Integer> perms) {
        this.perms.clear();
        this.perms.putAll(perms);
    }
}

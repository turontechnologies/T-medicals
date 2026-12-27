package com.turontechnologies.tmedicals.modules.platform.entity;

import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import com.turontechnologies.tmedicals.security.PlatformArea;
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

@Entity
@Table(name = "platform_role")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlatformRole extends StringIdEntity {

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(nullable = false)
    private boolean locked;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "platform_role_perm", joinColumns = @JoinColumn(name = "role_id"))
    @MapKeyColumn(name = "area")
    @Column(name = "level", nullable = false)
    private Map<PlatformArea, Integer> perms = new EnumMap<>(PlatformArea.class);

    public PlatformRole(String id, String name, String description, boolean locked, Map<PlatformArea, Integer> perms) {
        setId(id);
        this.name = name;
        this.description = description;
        this.locked = locked;
        this.perms.putAll(perms);
    }

    public void rename(String name, String description) {
        this.name = name;
        this.description = description;
    }

    /** Every area, 0 for no access. */
    public void setPerms(Map<PlatformArea, Integer> perms) {
        this.perms.clear();
        this.perms.putAll(perms);
    }

    public int level(PlatformArea area) {
        return perms.getOrDefault(area, 0);
    }
}

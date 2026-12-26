package com.turontechnologies.tmedicals.modules.laboratory.entity;

import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Length;

/** An image or PDF attached to a lab result, at most 5 MB. Never changed once saved. */
@Entity
@Table(name = "lab_file")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LabFile extends StringIdEntity {

    public static final int MAX_BYTES = 5 * 1024 * 1024;

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private String hospitalId;

    @Column(name = "lab_task_id", nullable = false, updatable = false)
    private String labTaskId;

    @Column(nullable = false, updatable = false, length = 200)
    private String name;

    @Column(name = "content_type", nullable = false, updatable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private int size;

    @Basic(fetch = FetchType.LAZY)
    @Column(nullable = false, updatable = false, length = Length.LONG32)
    private byte[] data;

    public LabFile(String id, String hospitalId, String labTaskId, String name, String contentType, byte[] data) {
        setId(id);
        this.hospitalId = hospitalId;
        this.labTaskId = labTaskId;
        this.name = name;
        this.contentType = contentType;
        this.size = data.length;
        this.data = data;
    }

    public LabFileRef ref() {
        return new LabFileRef(getId(), name, size, contentType);
    }
}

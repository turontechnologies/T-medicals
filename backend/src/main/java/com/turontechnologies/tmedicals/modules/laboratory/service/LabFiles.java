package com.turontechnologies.tmedicals.modules.laboratory.service;

import com.turontechnologies.tmedicals.common.exception.ApiException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabFileView;
import com.turontechnologies.tmedicals.modules.laboratory.dto.ResultInput;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabFile;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabFileRef;
import com.turontechnologies.tmedicals.modules.laboratory.repository.LabFileRepository;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Result files: images or PDFs up to 5 MB, sent as data URLs and served through signed links. */
@Service
@RequiredArgsConstructor
public class LabFiles {

    private static final Pattern DATA_URL = Pattern.compile("^data:([\\w.+-]+/[\\w.+-]+)(?:;[\\w=.+-]+)*;base64,(.*)$",
            Pattern.DOTALL);

    private final LabFileRepository files;
    private final IdGenerator ids;
    private final LabFileLinks links;

    /** What the browser gets for a file link. */
    public record Download(String name, String contentType, byte[] data) {}

    /**
     * The file a result should carry: a new upload, the current one kept by ID, or none.
     * Joins the caller's transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    LabFileRef resolve(String hospitalId, String labTaskId, ResultInput.FileInput in, LabFileRef current) {
        if (in == null) return null;
        boolean upload = in.dataUrl() != null && !in.dataUrl().isBlank();
        if (!upload) {
            if (in.id() != null && current != null && in.id().equals(current.id())) return current;
            throw FieldErrorsException.of("file", "Choose the file again.");
        }
        Matcher m = DATA_URL.matcher(in.dataUrl().trim());
        if (!m.matches()) throw FieldErrorsException.of("file", "That file couldn’t be read. Choose it again.");
        String type = m.group(1).toLowerCase(Locale.ROOT);
        if (!type.startsWith("image/") && !type.equals("application/pdf")) {
            throw FieldErrorsException.of("file", "Use an image or a PDF.");
        }
        // A base64 string this long is more than 5 MB once decoded; refuse it before decoding.
        if (m.group(2).length() > (LabFile.MAX_BYTES / 3 + 1) * 4 + 4) {
            throw FieldErrorsException.of("file", "Use a file under 5 MB.");
        }
        byte[] data;
        try {
            data = Base64.getMimeDecoder().decode(m.group(2));
        } catch (IllegalArgumentException e) {
            throw FieldErrorsException.of("file", "That file couldn’t be read. Choose it again.");
        }
        if (data.length == 0) throw FieldErrorsException.of("file", "That file is empty.");
        if (data.length > LabFile.MAX_BYTES) throw FieldErrorsException.of("file", "Use a file under 5 MB.");
        String name = in.name() == null || in.name().isBlank() ? "result" : in.name().trim();
        LabFile saved = files.save(new LabFile(ids.next(IdSequence.LAB_FILE), hospitalId, labTaskId, name, type, data));
        return saved.ref();
    }

    LabFileView view(LabFileRef ref) {
        return ref == null ? null : new LabFileView(ref.id(), ref.name(), ref.size(), ref.contentType(), links.url(ref.id()));
    }

    /** Opens a file from a signed link. A bad or expired link answers 403. */
    @Transactional(readOnly = true)
    public Download open(String id, long expires, String signature) {
        if (!links.valid(id, expires, signature)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This link has expired. Open the result again to get a new one.");
        }
        LabFile f = files.findById(id).orElseThrow(() -> new ResourceNotFoundException("File", id));
        return new Download(f.getName(), f.getContentType(), f.getData());
    }
}

package com.turontechnologies.tmedicals.modules.staff.dto;

import com.turontechnologies.tmedicals.modules.patients.dto.PhotoLimit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import lombok.Getter;

/**
 * The edit-staff dialog (contract §11.4). A field left out is unchanged; a field sent as {@code null}
 * is cleared, which the required fields refuse. Jackson calls a setter only for fields in the body.
 */
@Getter
public class StaffPatch {

    private final Set<String> sent = new HashSet<>();

    @Pattern(regexp = ".*\\S.*", message = "Enter the staff member’s name.")
    @Size(max = 120, message = "Use a shorter name.")
    private String name;

    @Pattern(regexp = ".*\\S.*", message = "Enter a job title.")
    @Size(max = 80, message = "Use a shorter job title.")
    private String title;

    @Email(message = "Check the email address.")
    @Pattern(regexp = ".*\\S.*", message = "Check the email address.")
    @Size(max = 200, message = "Check the email address.")
    private String email;

    @Pattern(regexp = ".*\\S.*", message = "Enter a phone number.")
    @Size(max = 30, message = "Enter a phone number.")
    private String phone;

    @Pattern(regexp = "Female|Male", message = "Choose sex.")
    private String sex;

    @Past(message = "Enter a date of birth in the past.")
    private LocalDate dob;

    private LocalDate employedAt;

    @Size(max = 60, message = "Use a shorter licence number.")
    private String licence;

    @Size(max = 400, message = "Use a shorter address.")
    private String address;

    @PhotoLimit
    private String photo;

    @Pattern(regexp = ".*\\S.*", message = "Choose a role.")
    private String roleId;

    @Valid
    private StaffNokInput nok;

    public boolean has(String field) {
        return sent.contains(field);
    }

    public void setName(String v) { name = v; sent.add("name"); }

    public void setTitle(String v) { title = v; sent.add("title"); }

    public void setEmail(String v) { email = v; sent.add("email"); }

    public void setPhone(String v) { phone = v; sent.add("phone"); }

    public void setSex(String v) { sex = v; sent.add("sex"); }

    public void setDob(LocalDate v) { dob = v; sent.add("dob"); }

    public void setEmployedAt(LocalDate v) { employedAt = v; sent.add("employedAt"); }

    public void setLicence(String v) { licence = v; sent.add("licence"); }

    public void setAddress(String v) { address = v; sent.add("address"); }

    public void setPhoto(String v) { photo = v; sent.add("photo"); }

    public void setRoleId(String v) { roleId = v; sent.add("roleId"); }

    public void setNok(StaffNokInput v) { nok = v; sent.add("nok"); }
}

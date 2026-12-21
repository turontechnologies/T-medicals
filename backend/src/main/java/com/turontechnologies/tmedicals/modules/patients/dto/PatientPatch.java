package com.turontechnologies.tmedicals.modules.patients.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.Getter;

/**
 * The edit-patient dialog (contract §5.4). A field left out is unchanged; a field sent as
 * {@code null} is cleared. Jackson calls a setter only for fields that are in the body, which is
 * how the two are told apart.
 */
@Getter
public class PatientPatch {

    private final Set<String> sent = new HashSet<>();

    @Pattern(regexp = ".*\\S.*", message = "Enter the patient’s name.")
    @Size(max = 120, message = "Use a shorter name.")
    private String name;

    @Pattern(regexp = "Female|Male", message = "Choose sex.")
    private String sex;

    @Past(message = "Enter a date of birth in the past.")
    private LocalDate dob;

    @Pattern(regexp = ".*\\S.*", message = "Enter a phone number.")
    @Size(max = 30, message = "Enter a phone number.")
    private String phone;

    @Email(message = "Check the email address.")
    @Size(max = 254, message = "Check the email address.")
    private String email;

    @Size(max = 300, message = "Use a shorter address.")
    private String address;

    @PhotoLimit
    private String photo;

    @Size(max = 5)
    private String blood;

    @Size(max = 5)
    private String genotype;

    private List<@NotBlank @Size(max = 120) String> allergies;

    private List<@NotBlank @Size(max = 120) String> conditions;

    private List<@NotBlank @Size(max = 120) String> medications;

    @Valid
    private HmoInput hmo;

    @Valid
    private NokInput nok;

    /** True if the field was in the request body, even as {@code null}. */
    public boolean has(String field) {
        return sent.contains(field);
    }

    public void setName(String v) { name = v; sent.add("name"); }

    public void setSex(String v) { sex = v; sent.add("sex"); }

    public void setDob(LocalDate v) { dob = v; sent.add("dob"); }

    public void setPhone(String v) { phone = v; sent.add("phone"); }

    public void setEmail(String v) { email = v; sent.add("email"); }

    public void setAddress(String v) { address = v; sent.add("address"); }

    public void setPhoto(String v) { photo = v; sent.add("photo"); }

    public void setBlood(String v) { blood = v; sent.add("blood"); }

    public void setGenotype(String v) { genotype = v; sent.add("genotype"); }

    public void setAllergies(List<String> v) { allergies = v; sent.add("allergies"); }

    public void setConditions(List<String> v) { conditions = v; sent.add("conditions"); }

    public void setMedications(List<String> v) { medications = v; sent.add("medications"); }

    public void setHmo(HmoInput v) { hmo = v; sent.add("hmo"); }

    public void setNok(NokInput v) { nok = v; sent.add("nok"); }
}

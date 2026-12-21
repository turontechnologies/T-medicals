package com.turontechnologies.tmedicals.modules.patients.dto;

import com.turontechnologies.tmedicals.modules.billing.dto.BillResponse;

/** A new patient and their registration bill, ready for the payment dialog. */
public record RegisteredPatient(PatientResponse patient, BillResponse bill) {}

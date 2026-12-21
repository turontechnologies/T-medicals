package com.turontechnologies.tmedicals.modules.consultations.dto;

import com.turontechnologies.tmedicals.modules.billing.dto.BillResponse;

/** A new consultation and its bill, ready for the payment dialog. */
public record Booked(ConsultationResponse consultation, BillResponse bill) {}

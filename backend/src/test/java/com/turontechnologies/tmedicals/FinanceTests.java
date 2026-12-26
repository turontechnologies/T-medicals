package com.turontechnologies.tmedicals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.security.Module;
import java.time.DayOfWeek;
import java.time.temporal.TemporalAdjusters;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Finance reports (contract §10). */
class FinanceTests extends HospitalApiTestBase {

    @Autowired private HospitalCalendar calendar;

    @Test
    void theSummaryAddsUpThePeriodAndOutstandingIsAsOfNow() throws Exception {
        JsonNode first = data(register(admin, patient("Bola Ade", "0803 900 0001")).andExpect(status().isCreated()));
        String registration = first.get("bill").get("id").asString();
        String patientId = first.get("patient").get("id").asString();
        pay(admin, registration, 2000, "Cash", null).andExpect(status().isOk());
        JsonNode booked = data(send(post(API + "/consultations"), admin,
                        Map.of("patientId", patientId, "typeId", "general", "doctorId", doctor()))
                .andExpect(status().isCreated()));
        pay(admin, booked.get("bill").get("id").asString(), 5000, "POS", "POS-1234").andExpect(status().isOk());
        String unpaid = data(register(admin, patient("Chidi Okeke", "0803 900 0002"))).get("bill").get("id").asString();
        send(post(API + "/bills/" + registration + "/refund"), admin, Map.of("amount", 500, "reason", "Charged twice"))
                .andExpect(status().isOk());

        String viewer = staffToken(Map.of(Module.FINANCE, 1));
        send(get(API + "/finance/summary"), admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refundsAwaiting", hasSize(1)))
                .andExpect(jsonPath("$.data.refundsAwaiting[0].billId").value(registration))
                .andExpect(jsonPath("$.data.refundsAwaiting[0].amount").value(500))
                .andExpect(jsonPath("$.data.refundsAwaiting[0].patientName").value("Bola Ade"));
        send(get(API + "/finance/summary"), viewer, null).andExpect(jsonPath("$.data.refundsAwaiting").doesNotExist());

        send(post(API + "/bills/" + registration + "/refund/decision"), approver(), Map.of("approve", true))
                .andExpect(status().isOk());

        long owed = balance(registration) + balance(unpaid);
        assertThat(owed).isEqualTo(500 + 2000);
        String today = calendar.today().toString();
        send(get(API + "/finance/summary?period=today"), admin, null)
                .andExpect(jsonPath("$.data.from").value(today))
                .andExpect(jsonPath("$.data.to").value(today))
                .andExpect(jsonPath("$.data.kpis.collected.amount").value(7000))
                .andExpect(jsonPath("$.data.kpis.collected.count").value(2))
                .andExpect(jsonPath("$.data.kpis.online.amount").value(0))
                .andExpect(jsonPath("$.data.kpis.online.percent").value(0))
                .andExpect(jsonPath("$.data.kpis.offline.amount").value(7000))
                .andExpect(jsonPath("$.data.kpis.refunded.amount").value(500))
                .andExpect(jsonPath("$.data.kpis.refunded.count").value(1))
                .andExpect(jsonPath("$.data.kpis.outstanding.amount").value(owed))
                .andExpect(jsonPath("$.data.kpis.outstanding.bills").value(2))
                .andExpect(jsonPath("$.data.byService[*].service",
                        contains("Consultation", "Registration", "Pharmacy", "Laboratory")))
                .andExpect(jsonPath("$.data.byService[0].amount").value(5000))
                .andExpect(jsonPath("$.data.byService[1].amount").value(1500))
                .andExpect(jsonPath("$.data.recent", hasSize(3)))
                .andExpect(jsonPath("$.data.recent[0].type").value("Refund"))
                .andExpect(jsonPath("$.data.recent[0].patientName").value("Bola Ade"))
                .andExpect(jsonPath("$.data.refundsAwaiting", hasSize(0)));

        // A period with nothing in it still shows what is owed now.
        String later = calendar.today().plusDays(5).toString();
        send(get(API + "/finance/summary?period=custom&from=" + later + "&to=" + later), admin, null)
                .andExpect(jsonPath("$.data.kpis.collected.amount").value(0))
                .andExpect(jsonPath("$.data.byService[0].amount").value(0))
                .andExpect(jsonPath("$.data.recent", hasSize(0)))
                .andExpect(jsonPath("$.data.kpis.outstanding.amount").value(owed));
        send(get(API + "/finance/summary?period=month"), admin, null)
                .andExpect(jsonPath("$.data.from").value(calendar.today().withDayOfMonth(1).toString()));

        send(get(API + "/finance/summary?period=custom"), admin, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose a start and end date."));
        send(get(API + "/finance/summary?period=custom&from=" + later + "&to=" + today), admin, null)
                .andExpect(jsonPath("$.message").value("The end date is before the start date."));
        send(get(API + "/finance/summary?period=decade"), admin, null).andExpect(status().isBadRequest());
        send(get(API + "/finance/summary"), staffToken(Map.of(Module.PATIENTS, 3)), null)
                .andExpect(status().isForbidden());
    }

    @Test
    void theSeriesIsNetOfRefundsOldestFirst() throws Exception {
        String bill = data(register(admin, patient("Dayo Bello", "0803 900 0003"))).get("bill").get("id").asString();
        pay(admin, bill, 2000, "Cash", null).andExpect(status().isOk());
        send(post(API + "/bills/" + bill + "/refund"), admin, Map.of("amount", 300, "reason", "Discount"))
                .andExpect(status().isOk());
        send(post(API + "/bills/" + bill + "/refund/decision"), approver(), Map.of("approve", true)).andExpect(status().isOk());

        var today = calendar.today();
        JsonNode daily = data(send(get(API + "/finance/series?granularity=daily"), admin, null)
                .andExpect(status().isOk()));
        assertThat(daily.get("points")).hasSize(30);
        JsonNode last = daily.get("points").get(29);
        assertThat(last.get("from").asString()).isEqualTo(today.toString());
        assertThat(last.get("value").asLong()).isEqualTo(1700);
        assertThat(last.get("tip").asString()).endsWith(String.valueOf(today.getYear()));
        assertThat(daily.get("points").get(0).get("from").asString()).isEqualTo(today.minusDays(29).toString());
        assertThat(daily.get("points").get(0).get("value").asLong()).isZero();

        JsonNode weekly = data(send(get(API + "/finance/series?granularity=weekly"), admin, null));
        assertThat(weekly.get("points")).hasSize(12);
        JsonNode week = weekly.get("points").get(11);
        var monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        assertThat(week.get("from").asString()).isEqualTo(monday.toString());
        assertThat(week.get("to").asString()).isEqualTo(monday.plusDays(6).toString());
        assertThat(week.get("tip").asString()).startsWith("Week of ");
        assertThat(week.get("value").asLong()).isEqualTo(1700);

        JsonNode monthly = data(send(get(API + "/finance/series"), admin, null));
        assertThat(monthly.get("granularity").asString()).isEqualTo("monthly");
        assertThat(monthly.get("points")).hasSize(12);
        JsonNode month = monthly.get("points").get(11);
        assertThat(month.get("label").asString()).hasSize(3);
        assertThat(month.get("tip").asString()).isEqualTo(month.get("label").asString() + " " + today.getYear());
        assertThat(month.get("value").asLong()).isEqualTo(1700);

        send(get(API + "/finance/series?granularity=hourly"), admin, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose daily, weekly or monthly."));
        send(get(API + "/finance/series"), staffToken(Map.of(Module.CONSULTATION, 3)), null)
                .andExpect(status().isForbidden());
    }

    /** Someone other than the requester, who may approve refunds. */
    private String approver() throws Exception {
        return staffToken(Map.of(Module.FINANCE, 3));
    }

    private String doctor() throws Exception {
        staffToken(Map.of(Module.CONSULTATION, 3), java.util.Set.of(
                com.turontechnologies.tmedicals.modules.staff.entity.Department.CONSULTATION));
        return lastStaffId;
    }

    private long balance(String bill) throws Exception {
        return data(send(get(API + "/bills/" + bill), admin, null)).get("totals").get("balance").asLong();
    }
}

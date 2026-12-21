package com.turontechnologies.tmedicals.modules.pharmacy.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.DrugInput;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.DrugResponse;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.DrugSummary;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.RestockInput;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.StockStatus;
import com.turontechnologies.tmedicals.modules.pharmacy.service.DrugService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Contract §7.9–7.12. */
@Tag(name = "Pharmacy: drugs")
@RestController
@RequestMapping("${app.api.base-path}/pharmacy/drugs")
@RequiredArgsConstructor
public class DrugController {

    private final DrugService drugs;

    @GetMapping
    public ApiResponse<PageResponse<DrugResponse>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) StockStatus stock,
            @RequestParam(defaultValue = "false") boolean inStock,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(drugs.list(q, category, stock, inStock, page, size));
    }

    @GetMapping("/summary")
    public ApiResponse<DrugSummary> summary() {
        return ApiResponse.ok(drugs.summary());
    }

    @GetMapping("/{id}")
    public ApiResponse<DrugResponse> get(@PathVariable String id) {
        return ApiResponse.ok(drugs.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DrugResponse> create(@Valid @RequestBody DrugInput in) {
        return ApiResponse.ok("Drug added.", drugs.create(in));
    }

    @PutMapping("/{id}")
    public ApiResponse<DrugResponse> update(@PathVariable String id, @Valid @RequestBody DrugInput in) {
        return ApiResponse.ok("Drug saved.", drugs.update(id, in));
    }

    @PostMapping("/{id}/restock")
    public ApiResponse<DrugResponse> restock(@PathVariable String id, @Valid @RequestBody RestockInput in) {
        return ApiResponse.ok("Stock received.", drugs.restock(id, in));
    }
}

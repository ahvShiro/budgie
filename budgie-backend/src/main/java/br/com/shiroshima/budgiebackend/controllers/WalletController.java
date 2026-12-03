package br.com.shiroshima.budgiebackend.controllers;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import br.com.shiroshima.budgiebackend.dtos.transaction.RecentTransactionDTO;
import br.com.shiroshima.budgiebackend.dtos.wallet.WalletListingDTO;
import br.com.shiroshima.budgiebackend.dtos.wallet.WalletRegisterDTO;
import br.com.shiroshima.budgiebackend.dtos.wallet.WalletResponseDTO;
import br.com.shiroshima.budgiebackend.dtos.wallet.WalletUpdateDTO;
import br.com.shiroshima.budgiebackend.services.WalletService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/wallet")
@RequiredArgsConstructor
public class WalletController {

    private final WalletService service;

    @PostMapping
    public ResponseEntity<WalletResponseDTO> postWallet(@Valid @RequestBody WalletRegisterDTO data) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.registerWallet(data));
    }

    @GetMapping
    public ResponseEntity<List<WalletListingDTO>> getWallets() {
        return ResponseEntity.ok(service.getWallets());
    }

    @GetMapping("/recent-transactions")
    public ResponseEntity<List<RecentTransactionDTO>> getRecentTransactions() {
        return ResponseEntity.ok(service.getRecentTransactions());
    }

    @GetMapping("/{id}/report")
    public ResponseEntity<byte[]> getReport(@PathVariable Long id, @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("budgie-carteira-" + id + "-" + month + ".csv").build().toString()).body(service.getMonthlyReport(id, month));
    }


    @GetMapping("/{id}")
    public ResponseEntity<WalletListingDTO> getWallet(@PathVariable Long id) {
        return ResponseEntity.ok(service.getWallet(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<WalletResponseDTO> updateWallet(@PathVariable Long id, @Valid @RequestBody WalletUpdateDTO data) {
        return ResponseEntity.ok(service.updateWallet(id, data));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> removeWallet(@PathVariable Long id) {
        service.removeWallet(id);
        return ResponseEntity.noContent().build();
    }

}

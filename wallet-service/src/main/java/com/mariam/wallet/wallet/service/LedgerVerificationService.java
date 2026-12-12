package com.mariam.wallet.wallet.service;

import com.mariam.wallet.wallet.api.dto.LedgerVerificationReport;
import com.mariam.wallet.wallet.domain.CurrencyTotals;
import com.mariam.wallet.wallet.domain.LedgerEntryRepository;
import com.mariam.wallet.wallet.domain.WalletLedgerBalance;
import com.mariam.wallet.wallet.domain.WalletRepository;
import com.mariam.wallet.wallet.domain.WalletType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Proves the books are consistent:
 * 1. per currency, total debits == total credits (the double-entry invariant), and
 * 2. every user wallet's cached balance == the balance derived from its ledger entries.
 * A production system would run this as a nightly reconciliation job.
 */
@Service
public class LedgerVerificationService {

    private final LedgerEntryRepository entries;
    private final WalletRepository wallets;

    public LedgerVerificationService(LedgerEntryRepository entries, WalletRepository wallets) {
        this.entries = entries;
        this.wallets = wallets;
    }

    @Transactional(readOnly = true)
    public LedgerVerificationReport verify() {
        List<CurrencyTotals> totals = entries.totalsByCurrency();
        Map<Long, BigDecimal> derived = entries.ledgerBalancesByWallet().stream()
                .collect(Collectors.toMap(WalletLedgerBalance::walletId, WalletLedgerBalance::balance));

        List<LedgerVerificationReport.Mismatch> mismatches = wallets.findByType(WalletType.USER).stream()
                .filter(w -> w.getBalance().compareTo(derived.getOrDefault(w.getId(), BigDecimal.ZERO)) != 0)
                .map(w -> new LedgerVerificationReport.Mismatch(w.getId(), w.getBalance(),
                        derived.getOrDefault(w.getId(), BigDecimal.ZERO)))
                .toList();

        boolean consistent = totals.stream().allMatch(CurrencyTotals::balanced) && mismatches.isEmpty();
        return new LedgerVerificationReport(consistent, totals, mismatches);
    }
}

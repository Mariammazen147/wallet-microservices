package com.mariam.wallet.wallet.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    Optional<Wallet> findByUserIdAndCurrency(Long userId, CurrencyCode currency);

    List<Wallet> findByUserIdOrderByCurrency(Long userId);

    Optional<Wallet> findBySystemCodeAndCurrency(SystemAccount systemCode, CurrencyCode currency);

    List<Wallet> findByType(WalletType type);
}

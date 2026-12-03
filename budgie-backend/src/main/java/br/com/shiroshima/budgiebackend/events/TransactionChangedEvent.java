package br.com.shiroshima.budgiebackend.events;

public record TransactionChangedEvent(
    Long walletId
) {}

package com.careloop.patient.crypto;

public class VaultShreddedException extends VaultException {
    public VaultShreddedException() {
        super("vault key destroyed", null);
    }
}

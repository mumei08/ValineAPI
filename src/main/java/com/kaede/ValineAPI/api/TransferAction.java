package com.kaede.ValineAPI.api;

public enum TransferAction {
    /** Report the amount transferable at the time of the call. */
    SIMULATE,
    /** Apply the transfer and report the amount moved. */
    EXECUTE
}

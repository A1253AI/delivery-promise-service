package com.supermart.delivery.promise;

public class UnknownZipException extends RuntimeException {

    public UnknownZipException(String zip) {
        super("Zip " + zip + " is not in the reference data");
    }
}

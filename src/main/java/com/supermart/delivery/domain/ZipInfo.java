package com.supermart.delivery.domain;

public record ZipInfo(String zip, String city, String state, double lat, double lon, String timezone) {

    /** First three digits: carriers publish coverage by zip3 (sectional center). */
    public String zip3() {
        return zip.substring(0, 3);
    }
}

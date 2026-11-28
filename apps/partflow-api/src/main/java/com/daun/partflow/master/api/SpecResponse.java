package com.daun.partflow.master.api;

import java.util.List;

public record SpecResponse(String specCode, String name, String fgItemCode, List<String> options) {
}

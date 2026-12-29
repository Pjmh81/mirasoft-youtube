package com.mirasoft.iptv;

import java.util.List;
import java.util.Map;

public class YtHttpResult {
    public int code;
    public String message;
    public Map<String, List<String>> headers;
    public String body;
    public String finalUrl;
}

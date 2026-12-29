package com.mirasoft.iptv;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Cliente HTTP que la app presta al motor de YouTube. */
public interface YtHttp {
    YtHttpResult execute(String method, String url, Map<String, List<String>> headers, byte[] body) throws IOException;
}

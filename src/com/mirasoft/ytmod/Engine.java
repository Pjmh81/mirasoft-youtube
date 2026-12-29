package com.mirasoft.ytmod;

import com.mirasoft.iptv.YtEngine;
import com.mirasoft.iptv.YtHttp;
import com.mirasoft.iptv.YtHttpResult;
import org.json.JSONArray;
import org.json.JSONObject;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.channel.ChannelInfoItem;
import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.playlist.PlaylistInfo;
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem;
import org.schabi.newpipe.extractor.kiosk.KioskExtractor;
import org.schabi.newpipe.extractor.search.SearchExtractor;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.channel.ChannelInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

/** Motor de YouTube basado en NewPipeExtractor. El mismo código va en la APK (versión integrada) y en el módulo actualizable. */
public class Engine implements YtEngine {
    private static final String TAG = "v0.27.2"; //TAG
    private static volatile YtHttp http;
    private static boolean inited = false;

    @Override public synchronized void init(YtHttp h) {
        http = h;
        if (inited) return;
        NewPipe.init(new Downloader() {
            @Override public Response execute(Request r) throws IOException, ReCaptchaException {
                YtHttpResult x = http.execute(r.httpMethod(), r.url(), r.headers(), local(r.url(), r.dataToSend()));
                if (x.code == 429) throw new ReCaptchaException("YouTube pide verificar que no eres un robot", r.url());
                String b = x.body == null ? "" : x.body;
                // «8.1 M de vistas»: sin el espacio, el extractor entiende el millón
                if ("es-419".equals(hl) && r.url().contains("/youtubei/v1/")) b = b.replaceAll("(\\d)[\\u00a0\\u202f ]([MK]) (de )?(vistas|visualizaciones|suscriptores)", "$1$2 $4");
                return new Response(x.code, x.message, x.headers, b, x.finalUrl);
            }
        });
        inited = true;
    }

    @Override public String version() { return TAG; }

    private static String bestThumb(List<Image> l) {
        if (l == null || l.isEmpty()) return "";
        Image best = l.get(l.size() - 1); int bh = -1;
        for (Image i : l) { int h = Math.max(i.getHeight(), i.getWidth()); if (h > bh) { bh = h; best = i; } }
        return best.getUrl();
    }
    private static JSONObject toJson(StreamInfoItem s) throws Exception {
        boolean live = s.getStreamType() == StreamType.LIVE_STREAM || s.getStreamType() == StreamType.AUDIO_LIVE_STREAM;
        String thumb = bestThumb(s.getThumbnails());
        return new JSONObject().put("url", s.getUrl()).put("title", s.getName() == null ? "" : s.getName()).put("channel", s.getUploaderName() == null ? "" : s.getUploaderName())
            .put("thumb", thumb).put("seconds", s.getDuration()).put("views", s.getViewCount()).put("live", live).put("ago", s.getTextualUploadDate() == null ? "" : s.getTextualUploadDate())
            .put("curl", s.getUploaderUrl() == null ? "" : s.getUploaderUrl()).put("avatar", bestThumb(s.getUploaderAvatars()));
    }
    private static String items(List<? extends InfoItem> l) throws Exception {
        JSONArray a = new JSONArray();
        for (InfoItem i : l) if (i instanceof StreamInfoItem) a.put(toJson((StreamInfoItem) i));
        return a.toString();
    }

    @Override public String search(String q) throws Exception {
        SearchExtractor ex = ServiceList.YouTube.getSearchExtractor(q, Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS), "");
        ex.fetchPage();
        return items(ex.getInitialPage().getItems());
    }

    private static volatile String hl = "", gl = "";
    /** El extractor solo sabe pedir YouTube en inglés: el idioma y el país se cambian en la propia petición de búsquedas, canales y sugerencias (nunca en la del vídeo). */
    private static byte[] local(String url, byte[] body) {
        if (hl.isEmpty() || body == null || !(url.contains("/youtubei/v1/search") || url.contains("/youtubei/v1/browse") || url.contains("/youtubei/v1/next"))) return body;
        String t = new String(body, java.nio.charset.StandardCharsets.UTF_8);
        return t.replaceFirst("\"hl\"\\s*:\\s*\"[^\"]*\"", "\"hl\":\"" + hl + "\"").replaceFirst("\"gl\"\\s*:\\s*\"[^\"]*\"", "\"gl\":\"" + gl + "\"").getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    @Override public void locale(String lang, String country) { hl = "es".equals(lang) && !"ES".equals(country) ? "es-419" : "zh".equals(lang) ? "zh-TW" : "pt".equals(lang) && "PT".equals(country) ? "pt-PT" : lang; gl = country; }

    private static class Cursor { SearchExtractor ex; Page next; }
    private static final java.util.LinkedHashMap<String, Cursor> cursors = new java.util.LinkedHashMap<String, Cursor>() { @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Cursor> e) { return size() > 8; } };
    private static int seq = 0;
    @Override public String searchPage(String q, String kind, String token) throws Exception {
        Cursor c; ListExtractor.InfoItemsPage<InfoItem> p;
        if (token == null || token.isEmpty()) {
            c = new Cursor();
            c.ex = ServiceList.YouTube.getSearchExtractor(q, Collections.singletonList("channels".equals(kind) ? YoutubeSearchQueryHandlerFactory.CHANNELS : YoutubeSearchQueryHandlerFactory.VIDEOS), "");
            c.ex.fetchPage(); p = c.ex.getInitialPage();
        } else {
            synchronized (cursors) { c = cursors.remove(token); }
            if (c == null || !Page.isValid(c.next)) return "{\"items\":[],\"next\":\"\"}";
            p = c.ex.getPage(c.next);
        }
        JSONArray a = new JSONArray();
        for (InfoItem i : p.getItems()) {
            if (i instanceof StreamInfoItem) a.put(toJson((StreamInfoItem) i));
            else if (i instanceof ChannelInfoItem) a.put(new JSONObject().put("url", i.getUrl()).put("name", i.getName() == null ? "" : i.getName()).put("avatar", bestThumb(i.getThumbnails())).put("subs", ((ChannelInfoItem) i).getSubscriberCount()));
        }
        String nx = "";
        if (p.hasNextPage() && !"channels".equals(kind)) { c.next = p.getNextPage(); synchronized (cursors) { nx = "c" + (++seq); cursors.put(nx, c); } }
        return new JSONObject().put("items", a).put("next", nx).toString();
    }

    @Override public String searchMusic(String q, String kind) throws Exception {
        String f = "albums".equals(kind) ? YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS : YoutubeSearchQueryHandlerFactory.MUSIC_SONGS;
        SearchExtractor ex = ServiceList.YouTube.getSearchExtractor(q, Collections.singletonList(f), "");
        ex.fetchPage();
        JSONArray a = new JSONArray();
        for (InfoItem i : ex.getInitialPage().getItems()) {
            if (i instanceof StreamInfoItem) a.put(toJson((StreamInfoItem) i));
            else if (i instanceof PlaylistInfoItem) {
                PlaylistInfoItem p = (PlaylistInfoItem) i;
                a.put(new JSONObject().put("album", true).put("url", p.getUrl()).put("title", p.getName() == null ? "" : p.getName())
                    .put("channel", p.getUploaderName() == null ? "" : p.getUploaderName()).put("thumb", bestThumb(p.getThumbnails())).put("seconds", 0).put("views", 0).put("live", false).put("ago", ""));
            }
        }
        return a.toString();
    }

    @Override public String playlist(String url) throws Exception {
        PlaylistInfo pi = PlaylistInfo.getInfo(ServiceList.YouTube, url);
        JSONArray t = new JSONArray();
        for (StreamInfoItem s : pi.getRelatedItems()) t.put(toJson(s));
        return new JSONObject().put("title", pi.getName() == null ? "" : pi.getName()).put("artist", pi.getUploaderName() == null ? "" : pi.getUploaderName())
            .put("thumb", bestThumb(pi.getThumbnails())).put("tracks", t).toString();
    }

    @Override public String trending() throws Exception {
        KioskExtractor<?> ex = ServiceList.YouTube.getKioskList().getDefaultKioskExtractor();
        ex.fetchPage();
        return items(ex.getInitialPage().getItems());
    }

    private static boolean isLive(StreamInfo i) { return i.getStreamType() == StreamType.LIVE_STREAM || i.getStreamType() == StreamType.AUDIO_LIVE_STREAM; }

    private static VideoStream bestMuxed(StreamInfo info) {
        VideoStream best = null;
        for (VideoStream v : info.getVideoStreams()) if (!v.isVideoOnly() && v.getDeliveryMethod() == DeliveryMethod.PROGRESSIVE_HTTP && (best == null || v.getHeight() > best.getHeight())) best = v;
        return best;
    }
    /** H.264 lo decodifican todos los equipos. AV1 (también viene en mp4) y otros solo se usan si no hay H.264: en muchos televisores y teléfonos se traban. */
    private static boolean h264(VideoStream v) { String c = v.getCodec(); return c == null || c.isEmpty() || c.startsWith("avc"); }
    private static VideoStream bestVideoOnly(StreamInfo info) { return bestVideoOnly(info, 1080); }
    private static VideoStream bestVideoOnly(StreamInfo info, int maxH) { VideoStream v = bestVideoOnly(info, maxH, true); return v != null ? v : bestVideoOnly(info, maxH, false); }
    private static VideoStream bestVideoOnly(StreamInfo info, int maxH, boolean only264) {
        VideoStream best = null;
        for (VideoStream v : info.getVideoOnlyStreams()) {
            if (v.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP || v.getFormat() == null || !"mp4".equals(v.getFormat().getSuffix()) || v.getHeight() > maxH || only264 && !h264(v)) continue;
            if (best == null || v.getHeight() * 100 + v.getFps() > best.getHeight() * 100 + best.getFps()) best = v;
        }
        return best;
    }
    private static AudioStream bestAudio(StreamInfo info) {
        AudioStream best = null;
        for (AudioStream a : info.getAudioStreams()) {
            if (a.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP || a.getFormat() == null || !"m4a".equals(a.getFormat().getSuffix())) continue;
            if (best == null || a.getAverageBitrate() > best.getAverageBitrate()) best = a;
        }
        return best;
    }

    /** Primero la lista HLS (adaptativa, con audio); si no hay, vídeo + audio por separado hasta 1080p; si no, el vídeo completo más alto. */
    private static JSONObject pick(StreamInfo info, boolean forCast, int maxH) throws Exception {
        boolean live = isLive(info);
        String hls = info.getHlsUrl();
        if (hls != null && !hls.trim().isEmpty()) return new JSONObject().put("url", hls).put("audio", "").put("hls", true).put("live", live).put("err", "");
        VideoStream muxed = bestMuxed(info);
        if (forCast) {
            if (muxed == null) return new JSONObject().put("url", "").put("err", "sin formato compatible con la TV");
            return new JSONObject().put("url", muxed.getContent()).put("audio", "").put("hls", false).put("live", live).put("err", "");
        }
        VideoStream v = bestVideoOnly(info, maxH); AudioStream a = bestAudio(info);
        if (v != null && a != null && (muxed == null || v.getHeight() > muxed.getHeight()))
            return new JSONObject().put("url", v.getContent()).put("audio", a.getContent()).put("hls", false).put("live", live).put("err", "");
        if (muxed != null) return new JSONObject().put("url", muxed.getContent()).put("audio", "").put("hls", false).put("live", live).put("err", "");
        return new JSONObject().put("url", "").put("err", "no hay formatos reproducibles");
    }

    @Override public String resolve(String url, boolean forCast) throws Exception { return resolveMax(url, forCast, 1080); }
    @Override public String resolveMax(String url, boolean forCast, int maxH) throws Exception {
        StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, url);
        JSONObject o = pick(info, forCast, maxH);
        try { o.put("related", new JSONArray(items(info.getRelatedItems()))); } catch (Throwable ignored) {}
        try { o.put("curl", info.getUploaderUrl()).put("avatar", bestThumb(info.getUploaderAvatars())); } catch (Throwable ignored) {}
        return o.toString();
    }

    @Override public String related(String url) throws Exception { return items(StreamInfo.getInfo(ServiceList.YouTube, url).getRelatedItems()); }

    @Override public String channel(String url) throws Exception {
        ChannelInfo c = ChannelInfo.getInfo(ServiceList.YouTube, url);
        String avatar = bestThumb(c.getAvatars()); JSONArray v = new JSONArray();
        for (ListLinkHandler t : c.getTabs()) if (t.getContentFilters().contains(ChannelTabs.VIDEOS)) {
            for (InfoItem i : ChannelTabInfo.getInfo(ServiceList.YouTube, t).getRelatedItems()) if (i instanceof StreamInfoItem) {
                JSONObject o = toJson((StreamInfoItem) i);
                if (o.optString("channel").isEmpty()) o.put("channel", c.getName());
                v.put(o.put("curl", url).put("avatar", avatar));
            }
            break;
        }
        return new JSONObject().put("name", c.getName()).put("url", url).put("avatar", avatar).put("videos", v).toString();
    }

    @Override public String streams(String url) throws Exception {
        StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, url);
        VideoStream muxed = bestMuxed(info), v = bestVideoOnly(info); AudioStream a = bestAudio(info);
        return new JSONObject().put("live", isLive(info))
            .put("muxedUrl", muxed == null ? "" : muxed.getContent()).put("muxedH", muxed == null ? 0 : muxed.getHeight())
            .put("videoUrl", v == null ? "" : v.getContent()).put("videoH", v == null ? 0 : v.getHeight())
            .put("audioUrl", a == null ? "" : a.getContent()).toString();
    }
}

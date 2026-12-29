package com.mirasoft.iptv;

/** Motor de YouTube. Lo implementa com.mirasoft.ytmod.Engine, que puede venir integrado en la APK o de un módulo firmado actualizable. */
public interface YtEngine {
    int API = 2;
    void init(YtHttp http);
    String version() ;
    /** Lista de vídeos en JSON: [{url,title,channel,thumb,seconds,views,live,ago}] */
    String search(String q) throws Exception;
    String trending() throws Exception;
    /** {url,audio,hls,live,err} */
    String resolve(String url, boolean forCast) throws Exception;
    /** Igual, sin pasar de [maxH] líneas de alto. */
    default String resolveMax(String url, boolean forCast, int maxH) throws Exception { return resolve(url, forCast); }
    /** {live,muxedUrl,muxedH,videoUrl,videoH,audioUrl} para guardar el vídeo */
    String streams(String url) throws Exception;
    /** Búsqueda de YouTube Music: kind = "songs" o "albums". Los álbumes llevan "album":true */
    String searchMusic(String q, String kind) throws Exception;
    /** Álbum o lista: {title,artist,thumb,tracks:[...]} */
    String playlist(String url) throws Exception;
    /** Vídeos que YouTube sugiere junto a este (mismo formato que search). Un módulo antiguo que no lo tenga devuelve una lista vacía. */
    default String related(String url) throws Exception { return "[]"; }
    /** Canal: {name,url,avatar,videos:[...]} con lo último que ha subido. */
    default String channel(String url) throws Exception { return "{}"; }
    /** Idioma y país de los resultados, títulos y fechas. */
    default void locale(String lang, String country) {}
    /** Búsqueda por páginas: kind = "videos" | "channels"; token vacío = primera. {items:[…], next:"token o vacío"} */
    default String searchPage(String q, String kind, String token) throws Exception { return token == null || token.isEmpty() ? "videos".equals(kind) ? "{\"items\":" + search(q) + ",\"next\":\"\"}" : "{\"items\":[],\"next\":\"\"}" : "{\"items\":[],\"next\":\"\"}"; }
}

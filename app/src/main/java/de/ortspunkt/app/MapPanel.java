package de.ortspunkt.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.webkit.*;
import java.util.Map;

final class MapPanel {
    interface Selection { void pick(double lat, double lon); }
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final Map<String,String> ASSETS = java.util.Collections.unmodifiableMap(makeAssets());
    private static java.util.HashMap<String,String> makeAssets() {
        java.util.HashMap<String,String> files = new java.util.HashMap<>();
        files.put("/map.html", "text/html");
        files.put("/map.js", "application/javascript");
        files.put("/map.css", "text/css");
        files.put("/leaflet/leaflet.js", "application/javascript");
        files.put("/leaflet/leaflet.css", "text/css");
        return files;
    }

    private final WebView view;
    private Place point, preview;
    private boolean ready;
    private String path = "[]";
    private Double liveLat, liveLon;
    private String languageScript(Activity activity) {
        org.json.JSONArray args=new org.json.JSONArray();
        for(int res:new int[]{R.string.map_label,R.string.map_missing,R.string.point,R.string.zoom_in,R.string.zoom_out}) args.put(activity.getString(res));
        return "setLanguage("+args+","+org.json.JSONObject.quote(activity.getResources().getConfiguration().getLocales().get(0).toLanguageTag())+")";
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    MapPanel(Activity activity, WebView view, Selection selection) {
        this.view = view;
        WebSettings settings = view.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);
        settings.setUserAgentString(settings.getUserAgentString() + " " + RoadRouter.USER_AGENT);
        view.addJavascriptInterface(new Object() {
            @JavascriptInterface public void picked(double lat, double lon) {
                activity.runOnUiThread(() -> {
                    if (!activity.isDestroyed() && !activity.isFinishing()) selection.pick(lat, lon);
                });
            }
        }, "Ortspunkt");
        view.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                Uri url = request.getUrl();
                String path = url.getPath();
                if ("https".equals(url.getScheme())) {
                    if ("tile.openstreetmap.org".equals(url.getHost()) && !request.isForMainFrame()) return null;
                    if ("appassets.androidplatform.net".equals(url.getHost()) && ASSETS.containsKey(path)) {
                        try {
                            return new WebResourceResponse(ASSETS.get(path), "UTF-8", activity.getAssets().open(path.substring(1)));
                        } catch (java.io.IOException ignored) { }
                    }
                }
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", null, null);
            }

            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                if (req.hasGesture() && "https://www.openstreetmap.org/copyright".equals(req.getUrl().toString())) {
                    Intent open = new Intent(Intent.ACTION_VIEW, req.getUrl());
                    if (open.resolveActivity(activity.getPackageManager()) != null) activity.startActivity(open);
                }
                return true;
            }

            @Override public void onPageFinished(WebView v, String url) {
                ready = true;
                view.evaluateJavascript(languageScript(activity),null);
                show(point, true);
                view.evaluateJavascript("drawRoute("+path+",true)",null);
                live(liveLat,liveLon);
                if(preview!=null)preview(preview,true);
            }
        });
        view.loadUrl(ORIGIN + "/map.html");
    }

    void show(Place point, boolean center) {
        this.point = point;
        if (ready && point != null) {
            view.evaluateJavascript("showPoint(" + point.lat + "," + point.lon + "," + center + ")", null);
        }
    }

    void preview(Place place,boolean center){
        preview=place;
        if(!ready)return;
        String args=place==null?"null,null,false":place.lat+","+place.lon+","+center;
        view.evaluateJavascript("showCandidate("+args+")",null);
    }

    void route(DriveRoute route, boolean fit) {
        path=route==null?"[]":route.mapPoints();
        if(ready) view.evaluateJavascript("drawRoute("+path+","+fit+")",null);
    }
    void live(Double lat, Double lon) {
        liveLat=lat; liveLon=lon;
        if(ready) view.evaluateJavascript("showLive("+lat+","+lon+")",null);
    }
    void close() {
        view.removeJavascriptInterface("Ortspunkt");
        ((android.view.ViewGroup) view.getParent()).removeView(view);
        view.destroy();
    }
}

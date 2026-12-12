package de.ortspunkt.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Place> favorites = new ArrayList<>();
    private Place point, candidate;
    private String candidateSession="";
    private MapPanel map;
    private EditText query;
    private Button toggle, star, search;
    private TextView name, details;
    private String draftId,displayRevision;
    private boolean changingRepeat;
    private int searchId;
    private boolean busy;
    private SharedPreferences prefs, options;
    private SessionStore store;
    private SessionStore.State session;
    private Button driveMode;
    private TourPlan tour;
    private long previewLeg, drawnLeg = -1;
    private double previewMeters;
    private int previewVisited;
    private CheckBox repeat;
    private Place origin;
    private DriveRoute route;
    private boolean road, flight, routing;
    private int routeGeneration;
    private long busyUntil;
    private final Runnable monitor = new Runnable() {
        public void run() {
            session = store.read();
            if(hasWindowFocus())MockService.ensureRunning(MainActivity.this,session,false);
            if(session.open() && !planning()){
                if(displayRevision==null || !displayRevision.equals(session.revision))loadActive();
                if(session.revision.equals(displayRevision)){syncCurrentPoint();syncTour();}
            }else if(!session.open()){
                if(!draftId.isEmpty())finishDraft();
                displayRevision=null;syncCurrentPoint();
            }
            render();
            map.live(session.open() && session.last>0 ? session.lat : null, session.open() && session.last>0 ? session.lon : null);
            ui.postDelayed(this,1500);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        View root = findViewById(R.id.root);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets edges = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                return insets;
            });
            root.requestApplyInsets();
        }
        prefs = getSharedPreferences("places", MODE_PRIVATE);
        options=getSharedPreferences("options",MODE_PRIVATE);
        draftId=prefs.getString("draftSession","");
        store=new SessionStore(this); session=store.read();
        try {
            JSONArray rows = new JSONArray(prefs.getString("favorites", "[]"));
            for (int i = 0; i < rows.length(); i++) favorites.add(new Place(rows.getJSONObject(i)));
            if (prefs.contains("last")) point = new Place(new JSONObject(prefs.getString("last", "")));
        } catch (JSONException | IllegalArgumentException ignored) { }

        try {
            if(prefs.contains("origin")) origin=new Place(new JSONObject(prefs.getString("origin","")));
            if(origin!=null && prefs.contains("geometry")) route=new DriveRoute(prefs.getString("geometry",""));
            road=prefs.getBoolean("road",false); flight=prefs.getBoolean("flight",false);
            if(prefs.contains("trip")) {
                tour=TourPlan.decode(prefs.getString("trip",""));
                previewLeg=prefs.getLong("previewLeg",0);
                previewMeters=Double.longBitsToDouble(prefs.getLong("previewMeters",0));
                previewVisited=prefs.getInt("previewVisited",0);
                if(!session.open() && ("asia".equals(tour.key) || "world".equals(tour.key)))clearRoute();
                else showLeg(previewLeg);
            }
        } catch(JSONException | IllegalArgumentException ignored) { clearRoute(); }

        query = findViewById(R.id.query);
        name = findViewById(R.id.pointName);
        details = findViewById(R.id.pointDetails);
        findViewById(R.id.info).setOnClickListener(v->startActivity(new Intent(this,ConnectionInfoActivity.class)));
        star = findViewById(R.id.star);
        toggle = findViewById(R.id.session);
        search = findViewById(R.id.search);
        driveMode=findViewById(R.id.driveMode);
        repeat=findViewById(R.id.repeat);
        repeat.setChecked(prefs.getBoolean("pendulum",false));
        repeat.setOnCheckedChangeListener((box,on)->{
            if(changingRepeat)return;
            prefs.edit().putBoolean("pendulum",on).apply();
            if(session.open() && !planning() && route!=null && tour==null && displayRevision!=null)
                store.setLoop(session.id,displayRevision,on);
        });
        findViewById(R.id.presets).setOnClickListener(v->startActivityForResult(new Intent(this,ToursActivity.class),42));
        findViewById(R.id.settings).setOnClickListener(v->startActivity(new Intent(this,SettingsActivity.class)));
        driveMode.setOnClickListener(v->{
            session=store.read();
            if(session.open()){
                if(planning()){finishDraft();displayRevision=null;loadActive();}
                else beginDraft();
            }else if(origin!=null) clearRoute();
            else if(point==null) toast(getString(R.string.choose_start));
            else {origin=point; prefs.edit().putString("origin",origin.json().toString()).apply();}
            render();
        });
        map = new MapPanel(this, findViewById(R.id.map), (lat,lon) -> {
            cancelSearch();
            choose(new Place(getString(R.string.point), lat, lon), false);
        });
        findViewById(R.id.switchHere).setOnClickListener(v->{
            if(candidate==null)return;
            if(!store.queueMotion(candidateSession,candidate.putInto(new Intent())).isEmpty())toast(getString(R.string.switch_pending));
            dismissCandidate();render();
        });
        findViewById(R.id.cancelSwitch).setOnClickListener(v->{dismissCandidate();map.show(point,true);render();});
        map.show(point, true);
        map.route(route,true);
        query.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH ||
                    (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                search(); return true;
            }
            return false;
        });
        search.setOnClickListener(v -> search());
        star.setOnClickListener(v -> editFavorite());
        findViewById(R.id.favorites).setOnClickListener(v -> showFavorites());
        toggle.setOnClickListener(v -> {
            session=store.read();
            if(planning()){
                if(route==null)chooseRoute();
                else applyDraft();
            }else if(session.open()) {
                beginDraft();render();
            } else if(origin!=null && route==null) chooseRoute();
            else prepareSession();
        });
        render();
    }

    private void choose(Place place, boolean center) {
        session=store.read();
        if(session.open() && !planning()){
            candidate=place;candidateSession=session.id;
            map.show(point,false);map.preview(place,center);render();return;
        }
        if(tour!=null){if(planning())beginDraft();else clearRoute();}
        if(origin!=null && (point==null || !place.samePoint(point))) {
            routeGeneration++; routing=false; route=null; map.route(null,false);
            prefs.edit().remove("geometry").apply();
        }
        point = place;
        prefs.edit().putString("last", point.json().toString()).apply();
        map.show(point, center);
        render();
    }

    private Place favoritePoint(){return candidate!=null?candidate:point;}
    private int savedIndex(Place selected) {
        if (selected != null) for (int i = 0; i < favorites.size(); i++) if (selected.samePoint(favorites.get(i))) return i;
        return -1;
    }

    private void render() {
        boolean running=session.open(),editing=planning();
        boolean needsEnd=origin!=null && (point==null || origin.samePoint(point));
        name.setText((!running || editing) && needsEnd ? getString(R.string.choose_end) : point==null ? getString(R.string.select_point) : point.name);
        details.setText((!running || editing) && needsEnd ? getString(R.string.end_hint) : route!=null ?
                getString(R.string.route_stats,getString(flight?R.string.flight:road?R.string.roads:R.string.line),route.length()/1000,running && !editing?session.speedKmh:chosenSpeed()) :
                point==null ? getString(R.string.tap_hint) : point.coordinates());
        if(tour!=null){
            name.setText(tour.title);
            int visited=previewVisited, total=tour.stops.size();
            details.setText(getString(R.string.stage,origin.name,point.name)+"\n"+
                getString(R.string.set_progress,visited,total,visited*100/total));
        }else if(running && !editing && route!=null && origin!=null && (session.repeat || session.leg%2==1)){
            boolean returning=session.leg%2==1;
            name.setText(getString(R.string.stage,returning?point.name:origin.name,returning?origin.name:point.name));
        }
        if(candidate!=null){name.setText(candidate.name);details.setText(candidate.coordinates());}
        findViewById(R.id.switchRow).setVisibility(candidate!=null && running?View.VISIBLE:View.GONE);
        star.setEnabled(favoritePoint()!=null && (candidate!=null || tour==null));
        boolean saved=savedIndex(favoritePoint())>=0;
        star.setText(saved?"★":"☆");
        star.setContentDescription(getString(saved?R.string.remove_fav:R.string.save_fav));
        driveMode.setVisibility(running && !editing?View.GONE:View.VISIBLE);
        driveMode.setText(editing?R.string.cancel_route:tour!=null?R.string.tour_clear:origin==null?R.string.plan:R.string.cancel_route);
        repeat.setVisibility(route!=null && tour==null?View.VISIBLE:View.GONE);
        if(running && !editing && route!=null && tour==null && session.revision.equals(displayRevision)){
            changingRepeat=true;
            repeat.setChecked(store.loop(session.id,displayRevision,session.repeat));
            changingRepeat=false;
        }
        boolean held=session.phase.equals("held");
        toggle.setEnabled(SystemClock.elapsedRealtime()>=busyUntil && ((running && !editing) || (point!=null && !needsEnd && !routing)));
        int action=running && !editing?R.string.plan:
                origin==null?R.string.start:route!=null?R.string.drive:routing?R.string.calculating:R.string.calc;
        toggle.setText(action);
        ((ImageButton)findViewById(R.id.info)).setColorFilter(running && (held || session.late() || session.phase.equals("retry"))?0xff922c22:0xff006951);
        search.setEnabled(!busy);
        search.setText(busy?R.string.searching:R.string.search);
    }

    private boolean planning(){return session.open() && session.id.equals(draftId);}
    private void finishDraft(){
        draftId="";prefs.edit().remove("draftSession").apply();
    }
    private void beginDraft(){
        Place destination=candidate;
        dismissCandidate();clearRoute();
        draftId=session.id;
        origin=new Place(getString(R.string.current_point),session.lat,session.lon);
        point=destination!=null?destination:origin;
        prefs.edit().putString("draftSession",draftId).putString("origin",origin.json().toString())
                .putString("last",point.json().toString()).apply();
        map.show(point,true);
    }
    private void applyDraft(){
        // The previous route keeps moving while the destination is being chosen.
        // Rebase local journeys at confirmation. Road geometry and saved tours have their own start.
        if(tour==null && !road && session.last>0){
            Place current=new Place(getString(R.string.current_point),session.lat,session.lon);
            if(!origin.samePoint(current)){
                try{
                    route=flight?DriveRoute.flight(current,point):DriveRoute.direct(current,point);
                    origin=current;
                }catch(IllegalArgumentException alreadyThere){
                    toast(getString(R.string.too_close));
                    return;
                }
            }
        }
        if(!store.queueMotion(draftId,movementCommand()).isEmpty()){
            finishDraft();
            loadActive();
            render();
        }
    }
    private void loadActive(){
        Intent plan=store.motion(session.id,"");
        try{
            if(plan==null && session.id.equals(prefs.getString("restartId","")))
                plan=Intent.parseUri(prefs.getString("restartCommand",""),Intent.URI_INTENT_SCHEME);
            if(plan==null)return;
            Place legacy=store.target(session.id);
            if(legacy!=null)plan=legacy.putInto(new Intent());
            String revision=plan.getStringExtra("revision");
            revision=revision==null?"":revision;
            if(revision.equals(displayRevision))return;
            clearRoute();
            point=new Place(plan.getStringExtra("name"),plan.getDoubleExtra("lat",session.lat),plan.getDoubleExtra("lon",session.lon));
            displayRevision=revision;
            SharedPreferences.Editor saved=prefs.edit();
            if(plan.hasExtra("tour")){
                tour=TourPlan.decode(plan.getStringExtra("tour"));
                boolean confirmed=revision.equals(session.revision);
                previewLeg=confirmed?session.leg:plan.getLongExtra("firstLeg",0);
                previewMeters=confirmed?session.meters:plan.getDoubleExtra("firstMeters",0);
                previewVisited=confirmed?session.visited:plan.getIntExtra("firstVisited",0);
                showLeg(previewLeg);
                saved.putString("trip",tour.encode()).putLong("previewLeg",previewLeg)
                        .putLong("previewMeters",Double.doubleToLongBits(previewMeters)).putInt("previewVisited",previewVisited);
            }else if(plan.hasExtra("route")){
                route=new DriveRoute(plan.getStringExtra("route"));
                origin=plan.hasExtra("origin")?new Place(new JSONObject(plan.getStringExtra("origin"))):
                        new Place(getString(R.string.current_point),route.lat[0],route.lon[0]);
                flight=plan.getBooleanExtra("flight",false);road=plan.getBooleanExtra("road",false);
                saved.putString("geometry",route.encoded).putString("origin",origin.json().toString()).putBoolean("flight",flight).putBoolean("road",road);
            }
            saved.putString("last",point.json().toString()).apply();
            map.show(point,route==null && candidate==null);map.route(route,true);
        }catch(JSONException | java.net.URISyntaxException | IllegalArgumentException e){android.util.Log.w("Ortspunkt","Route preview",e);}
    }
    private void clearRoute(){
        routeGeneration++; routing=false; origin=null; route=null; tour=null; drawnLeg=-1;
        previewLeg=0;previewMeters=0;previewVisited=0;
        prefs.edit().remove("trip").remove("previewLeg").remove("previewMeters").remove("previewVisited").apply();
        prefs.edit().remove("origin").remove("geometry").remove("road").remove("flight").apply();
        if(point!=null)prefs.edit().putString("last",point.json().toString()).apply();
        if(map!=null) map.route(null,false);
    }
    private void showLeg(long leg){
        if(tour==null || drawnLeg==leg)return;
        origin=tour.at(leg);point=tour.at(leg+1);route=tour.segment(leg);drawnLeg=leg;
        road=false;flight=tour.flight;
        if(map!=null){map.show(point,false);map.route(route,candidate==null);}
    }
    private void dismissCandidate(){
        candidate=null;candidateSession="";
        map.preview(null,false);
    }
    private void syncCurrentPoint(){
        if(candidate!=null && (!session.open() || !session.id.equals(candidateSession)))dismissCandidate();
        if(!session.open() && tour!=null && ("asia".equals(tour.key) || "world".equals(tour.key)))clearRoute();
        if(!session.open() || session.driving || session.last==0)return;
        Place current=new Place(session.label,session.lat,session.lon);
        if(origin!=null || point==null || !point.samePoint(current) || !current.name.equals(point.name)){
            clearRoute();point=current;
            prefs.edit().putString("last",point.json().toString()).apply();
            map.show(point,candidate==null);
        }
    }
    private void syncTour(){
        if(tour==null || !tour.checkpointKey().equals(session.tourKey) || tour.seed!=session.seed || session.last==0)return;
        previewLeg=session.leg;previewMeters=session.meters;previewVisited=session.visited;
        showLeg(previewLeg);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=42 || result!=RESULT_OK || data==null)return;
        session=store.read();
        if(session.open() && !planning())beginDraft();
        clearRoute();
        tour=TourPlan.decode(data.getStringExtra("tour"));
        previewLeg=data.getLongExtra("leg",0);previewMeters=data.getDoubleExtra("meters",0);previewVisited=data.getIntExtra("visited",0);
        showLeg(previewLeg);
        prefs.edit().putString("trip",tour.encode()).putLong("previewLeg",previewLeg)
            .putLong("previewMeters",Double.doubleToLongBits(previewMeters)).putInt("previewVisited",previewVisited)
            .putString("last",point.json().toString()).apply();
        render();
    }
    private void chooseRoute(){
        if(origin==null || point==null || origin.samePoint(point))return;
        String[] choices={getString(R.string.roads_choice),getString(R.string.line_choice),getString(R.string.flight_choice)};
        new AlertDialog.Builder(this).setTitle(R.string.route_options).setItems(choices,(d,which)->{
            if(which==0) new AlertDialog.Builder(this).setTitle(R.string.roads).setMessage(R.string.route_privacy)
                    .setPositiveButton(R.string.onward,(dialog,button)->calculate(0)).setNegativeButton(R.string.cancel,null).show();
            else calculate(which);
        }).setNegativeButton(R.string.cancel,null).show();
    }
    private int chosenSpeed(){return flight?options.getInt("airSpeed",850):options.getInt("speed",35);}
    private void calculate(int mode){
        boolean byRoad=mode==0;
        int request=++routeGeneration; Place from=origin,to=point;
        routing=true; render();
        worker.execute(()->{
            DriveRoute found=null;
            try {found=byRoad?RoadRouter.fetch(from,to):mode==2?DriveRoute.flight(from,to):DriveRoute.direct(from,to);}
            catch(java.io.IOException | JSONException | IllegalArgumentException e){android.util.Log.i("Ortspunkt","Route unavailable",e);}
            DriveRoute result=found;
            ui.post(()->{
                if(request!=routeGeneration || isDestroyed())return;
                routing=false;
                if(result==null)toast(getString(byRoad?R.string.route_fail:R.string.too_close));
                else {
                    route=result; road=byRoad; flight=mode==2;
                    prefs.edit().putString("geometry",route.encoded).putBoolean("road",road).putBoolean("flight",flight).apply();
                    map.route(route,true);
                }
                render();
            });
        });
    }

    private void editFavorite() {
        Place selected=favoritePoint();
        if(selected==null)return;
        int index = savedIndex(selected);
        if (index >= 0) {
            new AlertDialog.Builder(this).setMessage(getString(R.string.remove_prompt,favorites.get(index).name))
                    .setNegativeButton(getString(R.string.cancel), null).setPositiveButton(getString(R.string.remove), (d,w) -> {
                        favorites.remove(index); saveFavorites(); render();
                    }).show();
            return;
        }
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(selected.name);
        input.selectAll();
        new AlertDialog.Builder(this).setTitle(getString(R.string.fav_name)).setView(input)
                .setNegativeButton(getString(R.string.cancel), null).setPositiveButton(getString(R.string.save), (d,w) -> {
                    String label = input.getText().toString().trim();
                    Place saved = new Place(label.isEmpty() ? selected.name : label, selected.lat, selected.lon);
                    favorites.add(saved);saveFavorites();
                    if(!session.open() || planning())choose(saved,false);
                    else {if(candidate==selected)candidate=saved;render();}
                }).show();
    }

    private void saveFavorites() {
        JSONArray array = new JSONArray();
        for (Place place : favorites) array.put(place.json());
        prefs.edit().putString("favorites", array.toString()).apply();
    }

    private void showFavorites() {
        cancelSearch();
        if (favorites.isEmpty()) { toast(getString(R.string.empty_fav)); return; }
        showPlaces(getString(R.string.favorites), favorites, null);
    }

    private void showPlaces(String title, List<Place> list, String cityQuery) {
        String[] labels = new String[list.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = list.get(i).name;
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(title).setItems(labels, (d,i) -> choose(list.get(i), true))
                .setNegativeButton(getString(R.string.close), null);
        if (cityQuery != null && Geocoder.isPresent()) {
            dialog.setNeutralButton(getString(R.string.address_search), (d,w) -> geocode(cityQuery, beginSearch()));
        }
        dialog.show();
    }

    private int beginSearch() { busy = true; render(); return ++searchId; }
    private void cancelSearch() { searchId++; busy = false; if (toggle != null) render(); }

    private void search() {
        String term = query.getText().toString().trim();
        if (term.length() < 2) { query.setError(getString(R.string.two_letters)); return; }
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(query.getWindowToken(), 0);
        query.clearFocus();
        final int id = beginSearch();
        worker.execute(() -> {
            List<Place> towns;
            try { towns = CityIndex.search(getAssets(), term); } catch (java.io.IOException e) { towns = Collections.emptyList(); }
            final List<Place> result = towns;
            ui.post(() -> {
                if (id != searchId) return;
                if (result.isEmpty()) geocode(term, id);
                else { cancelSearch(); showPlaces(getString(R.string.cities), result, term); }
            });
        });
    }

    @SuppressWarnings("deprecation")
    private void geocode(String term, int id) {
        if (!Geocoder.isPresent()) { cancelSearch(); toast(getString(R.string.no_geocoder)); return; }
        Geocoder coder = new Geocoder(this, Locale.getDefault());
        ui.postDelayed(() -> { if (id == searchId) { cancelSearch(); toast(getString(R.string.search_timeout)); } }, 12000);
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                coder.getFromLocationName(term, 6, new Geocoder.GeocodeListener() {
                    public void onGeocode(List<Address> rows) { deliver(id, rows, false); }
                    public void onError(String reason) { deliver(id, Collections.emptyList(), true); }
                });
            } catch (RuntimeException e) { deliver(id, Collections.emptyList(), true); }
        } else {
            // A slow device geocoder must not block later searches in the local city index.
            new Thread(() -> {
                try { deliver(id, coder.getFromLocationName(term, 6), false); }
                catch (java.io.IOException | RuntimeException e) { deliver(id, Collections.emptyList(), true); }
            }, "adresssuche").start();
        }
    }

    private void deliver(int id, List<Address> rows, boolean failed) {
        ui.post(() -> {
            if (id != searchId) return;
            cancelSearch();
            List<Place> result = new ArrayList<>();
            if (rows != null) for (Address a : rows) {
                if (!a.hasLatitude() || !a.hasLongitude()) continue;
                String label = a.getAddressLine(0);
                if (label == null) label = a.getFeatureName();
                result.add(new Place(label == null ? getString(R.string.result) : label, a.getLatitude(), a.getLongitude()));
            }
            if (result.isEmpty()) toast(failed ? getString(R.string.search_down) : getString(R.string.no_result));
            else showPlaces(getString(R.string.addresses), result, null);
        });
    }

    private void prepareSession() {
        AppOpsManager ops = getSystemService(AppOpsManager.class);
        if (ops.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, android.os.Process.myUid(), getPackageName()) != AppOpsManager.MODE_ALLOWED) {
            new AlertDialog.Builder(this).setTitle(getString(R.string.select_app))
                    .setMessage(getString(R.string.mock_hint))
                    .setNegativeButton(getString(R.string.later), null).setPositiveButton(getString(R.string.dev_options), (d,w) -> {
                        try { startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); }
                        catch (ActivityNotFoundException e) { toast(getString(R.string.open_dev)); }
                    }).show();
            return;
        }
        if(Build.VERSION.SDK_INT>=28 && !getSystemService(LocationManager.class).isLocationEnabled()){
            new AlertDialog.Builder(this).setMessage(R.string.reason_location)
                .setPositiveButton(R.string.location_settings,(d,w)->startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                .setNegativeButton(R.string.cancel,null).show();return;
        }
        if(MockOutputs.hasPlay(this) && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
            new AlertDialog.Builder(this).setMessage(R.string.play_permission).setNegativeButton(R.string.cancel,null)
                .setPositiveButton(android.R.string.ok,(d,w)->requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION},20)).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean("askedNotices", false)) {
            prefs.edit().putBoolean("askedNotices", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 19);
        } else startSession();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == 19 && results.length > 0) startSession();
        if (code == 20 && results.length > 0){
            if(results[0]==PackageManager.PERMISSION_GRANTED)prepareSession();
            else new AlertDialog.Builder(this).setMessage(R.string.play_permission)
                .setPositiveButton(R.string.settings,(d,w)->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package",getPackageName(),null)))).setNegativeButton(R.string.cancel,null).show();
        }
    }

    private Intent movementCommand(){
        Intent command=point.putInto(new Intent());
        if(route!=null)command.putExtra("route",route.encoded).putExtra("flight",flight).putExtra("road",road)
                .putExtra("origin",origin.json().toString()).putExtra("repeat",tour==null && repeat.isChecked());
        if(tour!=null)command.putExtra("tour",tour.encode()).putExtra("firstLeg",previewLeg)
                .putExtra("firstMeters",previewMeters).putExtra("firstVisited",previewVisited);
        return command;
    }

    private void startSession() {
        if (point == null) return;
        try {
            if(store.read().open() || (origin!=null && route==null))return;
            store.publishOptions(options);
            Intent start=movementCommand().setClass(this,MockService.class);
            start.putExtra("session",UUID.randomUUID().toString()).putExtra("guard",options.getBoolean("guard",false))
                    .putExtra("awake",options.getBoolean("awake",true)).putExtra("speed",chosenSpeed())
                    .putExtra("altitude",options.getInt("altitude",10000)).putExtra("baseAltitude",options.getInt("baseAltitude",0));
            prefs.edit().putString("restartId",start.getStringExtra("session"))
                .putString("restartCommand",start.toUri(Intent.URI_INTENT_SCHEME)).commit();
            startForegroundService(start); busyUntil=SystemClock.elapsedRealtime()+1200; render();
        }
        catch (RuntimeException e) { toast(getString(R.string.start_failed)); }
    }

    @Override protected void onResume(){
        super.onResume();
        session=store.read();
        MockService.ensureRunning(this,session,false);
        try{
            JSONArray rows=new JSONArray(prefs.getString("favorites","[]"));
            List<Place> restored=new ArrayList<>();
            for(int i=0;i<rows.length();i++)restored.add(new Place(rows.getJSONObject(i)));
            favorites.clear();favorites.addAll(restored);
        }catch(JSONException | IllegalArgumentException ignored){}
        if(!session.open() || planning())repeat.setChecked(prefs.getBoolean("pendulum",false));
        render();
    }
    private void toast(String msg) { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); }
    @Override protected void onStart() { super.onStart(); ui.removeCallbacks(monitor); monitor.run(); }
    @Override protected void onStop() { ui.removeCallbacks(monitor); cancelSearch(); super.onStop(); }
    @Override protected void onDestroy() { searchId++; routeGeneration++; worker.shutdownNow(); store.close(); ui.removeCallbacksAndMessages(null); map.close(); super.onDestroy(); }
}

package local.kame.cinema;

import static local.kame.cinema.RemoteTest.*;
import static local.kame.cinema.SalonTest.*;
import java.util.*;

public final class Usage25Test {
  static class Session extends Home {
    int retryCount, plays;
    Item played;
    @Override void retryInputs() { retryCount++; beginInputs(); }
    @Override void launch(Item m) {
      if (m.input) {
        assert !confirmedInput(m);
        super.launch(m);
      } else {
        plays++;
        played = m;
        MediaChoice.remember(this,m);
      }
    }
  }

  static Home.Item programme(String provider, int n) {
    Home.Item m = episode(4);
    m.pkg = provider;
    m.link = "demo:series/" + n;
    m.providerId = "id-" + n;
    m.kind = n == 1 ? -1 : 0;
    m.type = n == 1 ? 1 : 3;
    if (m.type == 1) m.ep = m.season = "";
    m.len = m.type == 1 ? 0 : 1440000;
    m.pos = n == 0 ? 320000 : n == 2 ? 75000 : 0;
    m.year = "2026";
    m.genre = n == 1 ? "" : "Aventure";
    m.date = 6000 - n;
    m.art = "p0";
    return m;
  }

  static Session start25() {
    android.app.Activity.files.clear();
    Session tv = new Session();
    h = tv;
    h.global=h.getSharedPreferences("kame",0);
    h.global.edit().putString("theme","ice").putBoolean("cinema",true)
      .putBoolean("homeOnWake",true).putBoolean("motion",false).apply();
    h.selectProfile(0);
    h.screen=h.new Screen();
    for (int i=0; i<6; i++) h.pool.fixtures.put("p"+i, Scenery.landscape(i));
    load(programme(Home.C,0),programme(Home.J,1),programme(Home.A,2),
         film("Dernier métro","Comédie",1,21),film("Les dunes","Drame",4,63),
         film("L’archipel","Mystère",5,15),film("Les nuages","Aventure",2,0));
    h.go(0);
    return tv;
  }

  static void cinema() throws Exception {
    Session tv=start25();
    assert h.item().sources.size()==3 && h.screen.featured();
    draw("25-accueil");
    keys(UP,RIGHT,RIGHT,RIGHT,RIGHT);
    draw("25-raccourcis");
    assert h.screen.access.cursor==104 && h.screen.access.targets.get(104).label.contains("Sources");
    keys(OK);
    assert h.options.mode==Options24.SOURCES;
    draw("25-sources");
    assert h.screen.access.targets.get(4600).label.contains("5:20");
    assert h.screen.access.targets.values().stream().anyMatch(x->x.label.contains("Ouvrir la série"));
    keys(DOWN,DOWN);
    draw("25-serie");
    assert h.screen.access.targets.get(h.screen.access.cursor).label.contains("Ouvrir la série");
    keys(BACK);
    assert tv.plays==0 && !h.prefs.contains("sources24");
    draw(null);
    h.screen.access.targets.get(104).click.run();
    keys(DOWN,OK);
    assert tv.plays==1 && tv.played.pkg.equals(Home.A);
    assert h.preferred(h.item())==tv.played && !h.detail && h.options.mode==0;
    draw("25-preference");
    keys(UP,RIGHT,RIGHT,RIGHT,RIGHT,RIGHT,OK);
    assert h.options.together.keys.contains(h.item().key) && h.saved().isEmpty();
    draw("25-partage");
    draw(null);
    h.screen.access.targets.get(105).click.run();
    assert h.options.together.keys.isEmpty();
    draw(null);
    h.screen.access.targets.get(104).click.run();
    draw(null);
    Runnable old=h.screen.access.targets.get(4600).click;
    load(programme(Home.C,0));
    assert h.options.mode==0;
    old.run();
    assert tv.plays==1;
    System.out.println("Usage25Test • Trois plateformes, épisode et série, préférence, accès direct, partage et retrait, action périmée ignorée");
  }

  static void shared() throws Exception {
    start25();
    Home.Item saved=film("Brume","Comédie",3,0);
    Home.Item other=film("Le vent","Drame",4,0);
    load(saved,other);
    h.go(2);
    if(!h.item().title.equals("Brume")) keys(RIGHT);
    assert h.item()==saved;
    keys(UP, RIGHT, RIGHT, OK);
    assert h.options.together.keys.size()==1;
    h.changeProfile(2);
    h.go(4);
    assert h.current().title.equals(Options24.SHARED);
    h.toggle(other);
    Set<String> personal = new HashSet<>(h.selection.stored);
    load(other);
    h.go(4);
    assert h.review.count()==1 && h.review.sharedCount()==1 && !h.current().title.contains("vide");
    assert h.screen.listNotice().contains("Soirée");
    h.review.open();
    draw("25-partage-attente");
    keys(LEFT);
    draw(null);
    assert h.screen.access.targets.get(2250).label.contains("active");
    keys(RIGHT,OK,DOWN,OK);
    assert h.options.together.stored.size()==1;
    keys(OK,OK);
    draw("25-partage-retrait");
    keys(OK);
    assert h.options.together.stored.size()==1;
    keys(OK,DOWN);
    load(saved,other);
    keys(OK);
    assert h.options.together.keys.size()==1;
    h.review.close();
    load(other);
    h.review.open();
    keys(OK,OK,DOWN,OK);
    assert h.options.together.stored.isEmpty() && h.review.count()==0;
    assert personal.equals(h.selection.stored);
    h.review.close();
    // Two homonyms in an older shared list require a deliberate choice.
    h.global.edit().putStringSet("together24",Collections.singleton("brume")).apply();
    Home.Item alt=film("Brume","Aventure",4,0);
    load(saved,alt,other);
    h.go(4);
    h.review.open();
    assert h.review.sharedCount()==1;
    keys(OK);
    draw("25-partage-editions");
    keys(DOWN,OK,DOWN,OK);
    assert h.options.together.keys.contains(alt.key) && h.review.sharedCount()==0;
    assert h.selection.stored.equals(personal);
    h.changeProfile(0);
    assert h.options.together.keys.contains(alt.key) && h.saved().isEmpty();
    System.out.println("Usage25Test • Titres partagés indisponibles, garder, annuler, actualiser, retirer et réassocier sans toucher aux listes personnelles");
  }

  static void focus() throws Exception {
    SalonTest.Preview tv=Usage24Test.glacier();
    h.go(7);
    keys(OK,OK,OK,BACK);
    for(int i=0;i<8;i++) keys(UP);
    keys(BACK);
    draw("25-clavier");
    assert h.zone==2 && h.screen.access.cursor==200;
    keys(OK);
    assert h.query.equals("AAAA");
    h.query="";
    load(film("Brume","",2,0));
    h.go(7);
    keys(RIGHT, OK, UP);
    assert h.item()!=null && h.zone==0;
    load(film("Les dunes","",4,0));
    draw(null);
    assert h.zone==2 && h.screen.access.cursor==201;
    keys(MENU,DOWN,RIGHT,OK);
    draw("25-genre-indisponible");
    assert h.screen.access.targets.get(h.screen.access.cursor).label.contains("Genre indisponible");
    assert h.screen.access.targets.get(h.screen.access.cursor).click==null;
    keys(BACK);
    Home.Item before=episode(4), after=episode(4);
    after.desc="";
    load(before);
    h.onReturnToHome();
    keys(OK, DOWN, DOWN);
    load(after);
    draw("25-fiche-actualisee");
    assert h.screen.access.cursor==593;
    keys(OK);
    assert h.options.mode==0 && h.detailAction==0 && tv.launches==0;
    keys(DOWN,DOWN);
    load(before);
    assert h.detailAction==3;
    keys(OK);
    assert h.options.mode==Options24.TITLE;
    System.out.println("Usage25Test • Retour clavier, dernier résultat disparu, genre absent, mise à jour de la fiche sans activation involontaire");
  }

  static void pins() throws Exception {
    Session tv=start25();
    Home.Item ps=new Home.Item();
    ps.id="demo-hdmi"; ps.title="PlayStation 5"; ps.input=true;
    ps.state=1; ps.extra="En veille";
    h.publishInputs(Collections.singletonList(ps),false);
    h.pin(ps);
    h.publishInputs(Collections.emptyList(),false);
    assert h.pinned().size()==0;
    setting(Home.KEEP_PINS);
    keys(OK);
    draw("25-epingle-option");
    assert h.option(Home.KEEP_PINS);
    h.go(0);
    while (h.row>0) keys(UP);
    assert h.item().state==-2 && h.item().title.equals(ps.title);
    draw("25-ps5-absente");
    String onRetry=h.focusedCard();
    Runnable stale=h.screen.access.targets.get(100).click;
    keys(OK);
    assert tv.retryCount==1 && !h.confirmedInput(ps);
    h.publishInputs(Collections.singletonList(ps),false);
    assert h.item()==ps && h.confirmedInput(ps);
    assert !onRetry.equals(h.focusedCard());
    stale.run();
    assert tv.retryCount==1 && tv.plays==0;
    draw("25-ps5-presente");
    h.changeProfile(3);
    assert !h.option(Home.KEEP_PINS);
    h.changeProfile(0);
    assert h.option(Home.KEEP_PINS);
    System.out.println("Usage25Test • Épingle grisée par profil, réessai sans commutation, retour de la même entrée");
  }

  static void oldPreference() throws Exception {
    start25();
    Home.Item entry=programme(Home.J,1), remake=programme(Home.J,1);
    remake.year="1990";
    remake.providerId="id-remake";
    remake.link="demo:remake";
    String previous=entry.family()+"\u241f";
    h.prefs.edit().putStringSet("anime24", Collections.singleton("+"+previous)).apply();
    load(entry,remake);
    h.go(3);
    if(h.item()!=entry) keys(RIGHT);
    assert h.item()==entry && entry.animeOverride==null && MediaLinks.mayConfirm(h,entry);
    keys(OK,DOWN,DOWN,DOWN,OK,DOWN,DOWN);
    assert h.options.mode==Options24.TITLE && h.options.cursor==2;
    draw("25-edition-choix");
    keys(OK);
    assert h.options.mode==Options24.LINK && h.options.cursor==0;
    draw("25-edition-confirmation");
    keys(OK);
    assert h.options.mode==Options24.TITLE && entry.animeOverride==null;
    keys(OK,DOWN,OK);
    assert h.options.mode==Options24.TITLE;
    assert Boolean.TRUE.equals(entry.animeOverride) && remake.animeOverride==null;
    assert !MediaLinks.mayConfirm(h,entry);
    keys(BACK,BACK);
    h.changeProfile(3);
    assert entry.animeOverride==null;
    System.out.println("Usage25Test • Ancien choix sans année, annulation par défaut et rattachement confirmé à la bonne édition et au bon profil");
  }

  static void diagnostic() throws Exception {
    start25();
    assert Arrays.equals(Diagnostic25.counts(h.library), new int[]{3,3,1,5});
    HomeStatus.Attempt home=new HomeStatus.Attempt(h.getSharedPreferences(HomeStatus.FILE,0),false);
    home.finish(true);
    HomeStatus.Attempt wake=new HomeStatus.Attempt(h.getSharedPreferences(HomeStatus.FILE,0),true);
    wake.finish(true);
    setting(Home.DIAG);
    keys(OK);
    draw("25-diagnostic");
    assert h.screen.access.targets.get(4701).label.contains("confirmé");
    assert h.screen.access.targets.get(4703).label.contains("confirmé");
    assert h.screen.access.targets.get(4707).label.contains("5 sur 5");
    keys(OK);
    assert h.options.mode==0;
    System.out.println("Usage25Test • Diagnostic avec compteurs par titre, par plateforme et confirmations locales simulées");
  }

  public static void main(String[] args) throws Exception {
    if(!Usage25Test.class.desiredAssertionStatus())throw new IllegalStateException("Utiliser -ea");
    cinema();
    shared();
    focus();
    pins();
    oldPreference();
    diagnostic();
  }
}

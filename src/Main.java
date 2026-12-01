import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

record Hero(long id, String nick) {}
record Force(String type, double value) {}
record Weapon(String name, double skillAbility) {}
record GameSetup(Hero hero, Force force, Weapon weapon) {}
record Measurement<T>(T result, long elapsedNanos) {}

interface InterruptibleSupplier<T> {
    T get() throws InterruptedException;
}

class GamePreparationException extends RuntimeException {
    GamePreparationException(String message) {
        super(message);
    }
}

class GameService {

    private volatile long wynikObliczen;

    Hero getHero(long heroId) {
        delay(200);
        return new Hero(heroId, "Luke");
    }

    void broadcastInvitations(Hero hero) {
        delay(450);
    }

    Force fetchForceFromApi(Hero hero) {
        delay(300);
        return new Force("JavaPower", 100.0);
    }

    void extensiveBattlePreparing() {
        long koniec = System.nanoTime() + 600_000_000L;
        long x = 1;
        while (System.nanoTime() < koniec) {
            x = x * 31 + 7;
        }
        wynikObliczen = x;
    }

    Weapon prepareHeroForNextBattle(Hero hero, Force force) {
        delay(200);
        return new Weapon("Lightsaber", 50.0);
    }

    void delay(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    GameSetup prepareNewGame(long heroId) throws InterruptedException {
        if (heroId <= 0) {
            throw new IllegalArgumentException("heroId musi byc wieksze od 0");
        }
        extensiveBattlePreparing();
        Hero hero = getHero(heroId);
        broadcastInvitations(hero);
        Force force = fetchForceFromApi(hero);
        Weapon weapon = prepareHeroForNextBattle(hero, force);
        return new GameSetup(hero, force, weapon);
    }

    GameSetup prepareNewGameConcurrent(long heroId) throws InterruptedException {
        if (heroId <= 0) {
            throw new IllegalArgumentException("heroId musi byc wieksze od 0");
        }

        AtomicReference<Hero> heroRef = new AtomicReference<>();
        AtomicReference<Force> forceRef = new AtomicReference<>();
        AtomicReference<Weapon> weaponRef = new AtomicReference<>();

        AtomicBoolean op2Ok = new AtomicBoolean(false);
        AtomicBoolean op4Ok = new AtomicBoolean(false);

        Thread t4 = Thread.ofPlatform().name("op4").start(() -> {
            extensiveBattlePreparing();
            op4Ok.set(true);
        });

        Thread t1 = Thread.ofVirtual().name("op1").start(() -> {
            heroRef.set(getHero(heroId));
        });
        t1.join();
        Hero hero = heroRef.get();
        if (hero == null) {
            t4.join();
            throw new GamePreparationException("Nie udalo sie pobrac bohatera");
        }

        Thread t2 = Thread.ofVirtual().name("op2").start(() -> {
            broadcastInvitations(hero);
            op2Ok.set(true);
        });
        Thread t3 = Thread.ofVirtual().name("op3").start(() -> {
            forceRef.set(fetchForceFromApi(hero));
        });

        t3.join();
        Force force = forceRef.get();
        if (force == null) {
            t2.join();
            t4.join();
            throw new GamePreparationException("Nie udalo sie pobrac danych o sile");
        }
        Thread t5 = Thread.ofVirtual().name("op5").start(() -> {
            weaponRef.set(prepareHeroForNextBattle(hero, force));
        });

        t2.join();
        t4.join();
        t5.join();

        if (hero == null || force == null || weaponRef.get() == null
                || !op2Ok.get() || !op4Ok.get()) {
            throw new GamePreparationException("Cos poszlo nie tak");
        }
        return new GameSetup(hero, force, weaponRef.get());
    }
}

public class Main {

    static <T> Measurement<T> measure(InterruptibleSupplier<T> supplier) throws InterruptedException {
        long start = System.nanoTime();
        T wynik = supplier.get();
        long czas = System.nanoTime() - start;
        return new Measurement<>(wynik, czas);
    }

    static long mediana(List<Long> lista) {
        Collections.sort(lista);
        int n = lista.size();
        if (n % 2 == 1) {
            return lista.get(n / 2);
        }
        return (lista.get(n / 2 - 1) + lista.get(n / 2)) / 2;
    }

    public static void main(String[] args) throws InterruptedException {
        GameService service = new GameService();

        System.out.println("Start - to potrwa ok. 30 sekund, prosze czekac...");

        for (int i = 0; i < 3; i++) {
            System.out.println("Rozgrzewka " + (i + 1) + "/3");
            measure(() -> service.prepareNewGame(1));
            measure(() -> service.prepareNewGameConcurrent(1));
        }

        List<Long> seq = new ArrayList<>();
        List<Long> conc = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Measurement<GameSetup> a = measure(() -> service.prepareNewGame(1));
            Measurement<GameSetup> b = measure(() -> service.prepareNewGameConcurrent(1));
            seq.add(a.elapsedNanos() / 1_000_000);
            conc.add(b.elapsedNanos() / 1_000_000);
            System.out.println("Proba " + (i + 1) + "/10: seq=" + seq.get(i) + " ms, conc=" + conc.get(i) + " ms");
        }

        long medSeq = mediana(seq);
        long medConc = mediana(conc);
        System.out.println("Sekwencyjnie (mediana):  " + medSeq + " ms");
        System.out.println("Wspolbieznie (mediana):  " + medConc + " ms");
        System.out.println("Przyspieszenie S = " + (double) medSeq / medConc);
    }
}
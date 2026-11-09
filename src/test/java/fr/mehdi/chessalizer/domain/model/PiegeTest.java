package fr.mehdi.chessalizer.domain.model;

import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

public class PiegeTest {

        @Test
        void integerCache() {
            Integer a = 127, b = 127, c = 128, d = 128;
            // prédiction : a == b ?   c == d ?
            assertSame(a, b);
            assertNotSame(c, d);
            assertEquals(c, d);
            // les valeurs entre -128 et 127 sont stockés dans le cache du coup a == b mais c != d
            // par contre a.equals(b) et c.equals(d)
        }

        @Test
        void arraysAsList() {
            List<Integer> l = Arrays.asList(1, 2, 3);
            l.set(0, 9);   // prédiction ?
            assertThrows(UnsupportedOperationException.class, () -> l.add(4));
        }

        @Test
        void listOf() {
            List<Integer> l = List.of(1, 2, 3);
            assertThrows(UnsupportedOperationException.class, () -> l.set(0, 9));
            assertThrows(UnsupportedOperationException.class, () -> l.add(4));
        }

        @Test
        void listIsNotACopy(){
            Integer[] tab = {1, 2, 3};
            List<Integer> lRef = Arrays.asList(tab);
            List<Integer> lCopie = List.of(tab);
            tab[0] = 99;
            assertEquals(99, lRef.getFirst());
            assertEquals(1, lCopie.getFirst());

        }

    @Test
    void listUpdateTest(){
        List<Integer> noPairs = new ArrayList<>();
        noPairs.add(1); noPairs.add(2); noPairs.add(3); noPairs.add(4);

        /*
        for(var el : noPairs){
            if(el % 2 == 0){
                noPairs.remove(el);
            }
        }
        ###ConcurrentModificationException####
        */

        /*
        ####USING ITERATOR

        Iterator<Integer> it = noPairs.iterator();
        while(it.hasNext()){
            if(it.next() %2 == 0){
                it.remove();
            }
        }
         */

        noPairs.removeIf(n -> n%2 == 0 );
        assertEquals(List.of(1, 3), noPairs);
    }

    @Test
    void flatMap(){
        record Move(int ply, int cpLoss) {}
        List<List<Move>> games = List.of(
                List.of(new Move(1, 5), new Move(2, 320), new Move(3, 40)),
                List.of(new Move(1, 0), new Move(2, 120), new Move(3, 260), new Move(4, 15)));
        List<Move> allMoves;
        allMoves = games.stream().flatMap(Collection::stream).toList();
        long numberOfplys = allMoves.stream().filter(n -> n.cpLoss > 250).count();
        double perteMoyenneBlanc = allMoves.stream().filter(n -> n.ply % 2 != 0).mapToInt(el -> el.cpLoss).average().orElse(0);

        Map<Boolean, Double> moyennes = allMoves.stream().collect(Collectors.partitioningBy(m -> m.ply() % 2 != 0, Collectors.averagingInt(Move::cpLoss)));
        DoubleSummaryStatistics parPhase = allMoves.stream().collect(Collectors.summarizingDouble(Move::cpLoss));
    }

        static List<Integer> supprimerDoublons(List<Integer> liste) {
            return new ArrayList<>(new LinkedHashSet<>(liste));
        }

        static void supprimerPairs(List<Integer> impairList) {
                for(var element: impairList){
                    if(element % 2 != 0) {
                        impairList.remove(element);
                    }
                }
        }
    }

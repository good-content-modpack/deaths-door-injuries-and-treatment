package com.goodcontent.deathsdoor.network;

import com.goodcontent.deathsdoor.state.BodySnapshot;
import com.goodcontent.deathsdoor.state.MaimType;
import com.goodcontent.deathsdoor.state.Region;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** The subject-owned part of a body view is identical for every authorized recipient. */
final class BodyViewRows {
    private BodyViewRows() {}

    static final class Cache {
        private BodySnapshot previous;
        private List<BodyView.RegionView> rows;
        List<BodyView.RegionView> get(BodySnapshot snapshot) {
            if (previous == null || previous.treatmentHistory() != snapshot.treatmentHistory()
                    || !previous.activeMaims().equals(snapshot.activeMaims())
                    || previous.traumaCount() != snapshot.traumaCount() || !previous.tuning().equals(snapshot.tuning())) {
                rows = from(snapshot);
                previous = snapshot;
            }
            return rows;
        }
    }

    static List<BodyView.RegionView> from(BodySnapshot snapshot) {
        Region[] regions = Region.values();
        MaimType[] kinds = MaimType.values();
        int[][] active = new int[regions.length][kinds.length];
        int[][] treated = new int[regions.length][kinds.length];
        for (var maim : snapshot.activeMaims()) active[maim.region().ordinal()][maim.type().ordinal()]++;
        for (var record : snapshot.treatmentHistory()) treated[record.region().ordinal()][record.type().ordinal()]++;
        var rows = new ArrayList<BodyView.RegionView>(regions.length);
        for (Region region : regions) {
            var present = new EnumMap<MaimType, Integer>(MaimType.class);
            var cured = new EnumMap<MaimType, Integer>(MaimType.class);
            for (MaimType type : kinds) {
                present.put(type, active[region.ordinal()][type.ordinal()]);
                cured.put(type, treated[region.ordinal()][type.ordinal()]);
            }
            rows.add(new BodyView.RegionView(region, present, snapshot.regionalReduction(region), cured));
        }
        return List.copyOf(rows);
    }
}

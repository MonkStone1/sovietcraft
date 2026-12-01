package ru.sovietcraft.city;

import net.minecraft.server.level.ServerLevel;
import ru.sovietcraft.city.CityGeometry.HouseSite;
import ru.sovietcraft.core.Pen;

import java.util.ArrayList;
import java.util.List;

/** План стройки: именованные шаги, которые оркестратор выполняет по одному и сохраняет позицию. */
final class CityPlan {
    private CityPlan() { }

    static List<BuildStep> steps(ServerLevel ow, int ox, int oy, int oz) {
        List<BuildStep> st = new ArrayList<>();
        CityBuilder builder = new CityBuilder();
        Pen c = new Pen(ow, ox, oy, oz);

        for (int z = CityGeometry.Z0; z <= CityGeometry.Z1; z++) {
            final int zz = z;
            st.add(new BuildStep("выравнивание z=" + zz, () -> builder.terraformRow(c, zz)));
        }
        st.add(new BuildStep("декор площади", () -> builder.decor(c)));

        for (HouseSite pos : CityGeometry.khrushkas()) {
            Pen b = c.at(pos.x, pos.z);
            for (int k = 0; k < CityGeometry.KH_FLOORS; k++) {
                final int kk = k;
                st.add(new BuildStep("хрущёвка " + pos.x + "," + pos.z + " · этаж " + kk, () -> builder.khrushFloor(b, kk)));
            }
            st.add(new BuildStep("крыша хрущёвки " + pos.x + "," + pos.z, () -> builder.khrushRoof(b)));
        }
        for (CityGeometry.Inst in : CityGeometry.institutions()) {
            Pen b = c.at(in.bx, in.bz);
            for (int f = 0; f < in.floors; f++) {
                final int ff = f;
                st.add(new BuildStep(in.label + " · этаж " + ff, () -> builder.instFloor(b, in, ff)));
            }
            st.add(new BuildStep(in.label + " · крыша", () -> builder.instRoof(b, in)));
        }
        st.addAll(extraSteps(ow, ox, oy, oz));
        return st;
    }

    static List<BuildStep> extraSteps(ServerLevel ow, int ox, int oy, int oz) {
        List<BuildStep> st = new ArrayList<>();
        CityBuilder builder = new CityBuilder();
        Pen c = new Pen(ow, ox, oy, oz);
        for (HouseSite pos : CityGeometry.khrushkas()) {
            Pen b = c.at(pos.x, pos.z);
            for (int k = 0; k < CityGeometry.KH_FLOORS; k++) {
                final int kk = k;
                st.add(new BuildStep("обстановка хрущёвки " + pos.x + "," + pos.z + " · этаж " + kk, () -> builder.khrushExtras(b, kk)));
            }
        }
        Pen cb = c.at(CityGeometry.CANTEEN.bx, CityGeometry.CANTEEN.bz);
        st.add(new BuildStep("столовая · стены", () -> builder.instFloor(cb, CityGeometry.CANTEEN, 0)));
        st.add(new BuildStep("столовая · крыша", () -> builder.instRoof(cb, CityGeometry.CANTEEN)));
        st.add(new BuildStep("столовая · интерьер", () -> builder.canteenInterior(cb)));
        for (CityGeometry.Inst in : new CityGeometry.Inst[] { CityGeometry.SCHOOL, CityGeometry.UNIVERSITY, CityGeometry.HR, CityGeometry.CANTEEN }) {
            Pen b = c.at(in.bx, in.bz);
            st.add(new BuildStep(in.label + " · обстановка", () -> builder.instExtras(b, in)));
        }
        st.add(new BuildStep("дворовые площадки и озеленение", () -> builder.decorExtras(c)));
        st.add(new BuildStep("службы и стенды", () -> CityDecor.CityDecor.spawnExtras(ow)));
        st.add(new BuildStep("преподаватели и таблички", () -> CityDecor.CityDecor.spawnEducationExtras(ow)));
        return st;
    }
}

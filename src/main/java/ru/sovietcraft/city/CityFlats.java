package ru.sovietcraft.city;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** Реестр квартир, производных от планировки хрущёвок в одном городе. */
public final class CityFlats {
    private List<Apartment> apartments = List.of();

    /** Квартира в хрущёвке: область, кровать, точка «дома». Вместимость равна числу кроватей. */
    public record Apartment(int index, String label, BlockPos min, BlockPos max, BlockPos bed, BlockPos spawn) {
        /** Возвращает вместимость квартиры. */
        public int capacity() { return 2; }

        /** Проверяет, находится ли блок в объёме квартиры. */
        public boolean contains(BlockPos pos) {
            return pos.getX() >= min.getX() && pos.getX() <= max.getX()
                && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
        }
    }

    /** Возвращает неизменяемый снимок квартир города. */
    public List<Apartment> apartments() {
        return apartments;
    }

    /** Находит квартиру, содержащую блок, либо возвращает {@code null}. */
    public Apartment apartmentAt(BlockPos pos) {
        for (Apartment apartment : apartments) if (apartment.contains(pos)) return apartment;
        return null;
    }

    /** Перестраивает производный список квартир для нового начала города. */
    public void planApartments(int ox, int oy, int oz) {
        List<Apartment> planned = new ArrayList<>();
        int index = 0;
        for (int building = 0; building < CityGeometry.khrushkas().size(); building++) {
            CityGeometry.HouseSite site = CityGeometry.khrushkas().get(building);
            int bx = site.x(), bz = site.z();
            for (int section = 0; section < CityGeometry.KH_SECTIONS; section++) {
                int xs = section * CityGeometry.KH_PITCH;
                for (int floor = 0; floor < CityGeometry.KH_FLOORS; floor++) {
                    int fy = CityGeometry.KH_H * floor;
                    for (int side = 0; side < 2; side++) {
                        int xa = side == 0 ? xs + 1 : xs + 9;
                        int bedX = side == 0 ? xs + 1 : xs + 12;
                        int spawnX = side == 0 ? xs + 3 : xs + 10;
                        int number = section * 10 + floor * 2 + side + 1;
                        String label = "Хрущёвка №" + (building + 1) + ", подъезд " + (section + 1)
                            + ", этаж " + (floor + 1) + ", кв. " + number;
                        planned.add(new Apartment(index++, label,
                            worldPos(ox, oy, oz, bx + xa, fy + 1, bz + 1),
                            worldPos(ox, oy, oz, bx + xa + 3, fy + 3, bz + 10),
                            worldPos(ox, oy, oz, bx + bedX, fy + 1, bz + 2),
                            worldPos(ox, oy, oz, bx + spawnX, fy + 1, bz + 3)));
                    }
                }
            }
        }
        apartments = List.copyOf(planned);
    }

    /** Удаляет производные данные перед загрузкой другого мира. */
    public void clear() {
        apartments = List.of();
    }

    private static BlockPos worldPos(int ox, int oy, int oz, int x, int y, int z) {
        return new BlockPos(ox + x, oy + y, oz + z);
    }
}

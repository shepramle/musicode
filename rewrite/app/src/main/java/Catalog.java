package app.musicode.player;

import androidx.annotation.NonNull;
import androidx.room.*;
import java.util.List;

@Database(entities={Catalog.Entry.class},version=1,exportSchema=false)
public abstract class Catalog extends RoomDatabase {
    @Entity(primaryKeys={"tree","doc"})
    public static class Entry {
        @NonNull public String tree="", doc="", path="", title="", artist="", album="", uri="";
        public String cover;
        public long modified, size, duration;
    }
    @Dao public interface Index {
        @Query("SELECT * FROM Entry WHERE tree=:tree") List<Entry> read(String tree);
        @Query("DELETE FROM Entry WHERE tree=:tree") void invalidate(String tree);
        @Insert void insert(List<Entry> rows);
        @Transaction default void publish(String tree,List<Entry> rows) {
            invalidate(tree);
            insert(rows);
        }
    }
    public abstract Index index();
}

package android.content;
import java.util.ArrayList;
import java.util.List;

public class IntentFilter {
    public final List<String> actions = new ArrayList<>();
    public IntentFilter(String action) { actions.add(action); }
    public boolean hasAction(String action) { return actions.contains(action); }
}

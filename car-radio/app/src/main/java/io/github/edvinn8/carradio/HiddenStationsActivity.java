package io.github.edvinn8.carradio;

import android.app.Activity;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Settings → Hidden stations: the stations left out of every list, each with "Unhide". */
public class HiddenStationsActivity extends Activity {
    private StationStore store;
    private AppColors colors;
    private TextView empty;
    private final Adapter adapter = new Adapter();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hidden);
        colors = AppColors.get(this);
        colors.apply(this);
        store = new StationStore(this);
        findViewById(R.id.hidden_back).setOnClickListener(v -> finish());
        empty = findViewById(R.id.hidden_empty);
        ((ListView) findViewById(R.id.hidden_list)).setAdapter(adapter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (colors.isStale()) {
            recreate();
            return;
        }
        refresh();
    }

    private void refresh() {
        adapter.stations = store.getHidden();
        adapter.notifyDataSetChanged();
        empty.setVisibility(adapter.stations.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private final class Adapter extends BaseAdapter {
        List<Station> stations = new ArrayList<>();

        @Override public int getCount() { return stations.size(); }
        @Override public Station getItem(int position) { return stations.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView;
            if (view == null) {
                view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_hidden, parent, false);
                view.findViewById(R.id.hidden_logo).setClipToOutline(true);
                colors.applyTo(view);
            }
            Station station = getItem(position);
            StationArt.load(view.findViewById(R.id.hidden_logo), station);
            ((TextView) view.findViewById(R.id.hidden_name)).setText(station.name);
            Button unhide = view.findViewById(R.id.hidden_unhide);
            unhide.setContentDescription(getString(R.string.hidden_unhide_named, station.name));
            unhide.setOnClickListener(v -> {
                store.unhide(station.id);
                refresh();
            });
            return view;
        }
    }
}

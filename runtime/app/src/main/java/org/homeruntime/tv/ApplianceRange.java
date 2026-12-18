package org.homeruntime.tv;

import java.util.Set;
import org.json.JSONObject;

/** Numeric controls are derived from capabilities, never from a friendly name. */
record ApplianceRange(String service,String key,int label,String unit,double min,double step,int count,int index) {
    double value(int position) {
        if (position < 0 || position > count) throw new IllegalArgumentException();
        double v = min + position * step;
        return key.equals("temperature") ? Math.round(v*100)/100d : Math.round(v);
    }

    Appliance.Action select(int position) {
        double v = value(position);
        return new Appliance.Action(service,label,key,key.equals("volume_level") ? v/100d : v);
    }

    boolean accepts(Appliance.Action a) {
        if (a.value()==null || !Double.isFinite(a.value())) return false;
        int position = (int)Math.round((a.value()*(key.equals("volume_level") ? 100 : 1)-min)/step);
        return position>=0 && position<=count && select(position).equals(a);
    }

    static ApplianceRange from(JSONObject state) {
        var attrs = state.optJSONObject("attributes");
        String status = state.optString("state");
        if (attrs==null || Set.of("unknown","unavailable","").contains(status)) return null;
        int flags = attrs.optInt("supported_features");
        return switch (Appliance.domain(state.optString("entity_id"))) {
            case "fan" -> {
                if ((flags&1)==0 || !"on".equals(status)) yield null;
                double step = attrs.optDouble("percentage_step",1);
                yield range("set_percentage","percentage",R.string.unit_speed,"%",step,100,step,attrs.optDouble("percentage"));
            }
            case "cover" -> (flags&4)!=0 && Appliance.shade(attrs)
                    ? range("set_cover_position","position",R.string.unit_position,"%",0,100,1,attrs.optDouble("current_position")) : null;
            case "media_player" -> (flags&4)!=0
                    ? range("volume_set","volume_level",R.string.unit_volume,"%",0,100,1,attrs.optDouble("volume_level")*100) : null;
            case "humidifier" -> range("set_humidity","humidity",R.string.unit_humidity,"%",attrs.optDouble("min_humidity"),
                    attrs.optDouble("max_humidity"),1,attrs.optDouble("humidity"));
            case "climate","water_heater" -> (flags&1)!=0 && !"off".equals(status) && attrs.has("temperature_unit")
                    ? range("set_temperature","temperature",R.string.unit_target,attrs.optString("temperature_unit"),
                    attrs.optDouble("min_temp"),attrs.optDouble("max_temp"),attrs.optDouble("target_temp_step",1),
                    attrs.optDouble("temperature")) : null;
            default -> null;
        };
    }

    private static ApplianceRange range(String service,String key,int label,String unit,double min,double max,double step,double current) {
        if (!Double.isFinite(min+max+step+current) || step<=0 || max<=min || current<min-.5 || current>max+.5) return null;
        if ("temperature".equals(key) && step==1) min=Math.ceil(min);
        int count=(int)Math.floor((max-min)/step+.000001);
        if (count<1 || count>1000) return null;
        int index=Math.max(0,Math.min(count,(int)Math.round((current-min)/step)));
        return new ApplianceRange(service,key,label,unit,min,step,count,index);
    }
}

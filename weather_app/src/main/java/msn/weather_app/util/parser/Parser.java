package msn.weather_app.util.parser;

import java.util.ArrayList;
/**
 * interfaccia contenente il metodo astratto load()
 * @author Alessandro Minutillo 
 */
public interface Parser<E>{
	public ArrayList<E> load();
}

package android.view;
import android.util.DisplayMetrics;
public class Display {
    public void getRealMetrics(DisplayMetrics dm) { dm.widthPixels = 1080; dm.heightPixels = 2400; }
    public void getMetrics(DisplayMetrics dm) { getRealMetrics(dm); }
}

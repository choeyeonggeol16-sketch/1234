import java.util.Random;
import l1j.server.server.model.world.instance.raid.spawn.RaidNpcSpawn;

public class BoundsCheck extends RaidNpcSpawn {
    int writes;
    BoundsCheck(int l,int t,int r,int b) {
        super(100,ST_RECT,1,l,t,r,b,0);
    }
    @Override public void setPos(int l,int t,int r,int b) {
        writes++;
        super.setPos(l,t,r,b);
    }
    void verify(int l,int t,int r,int b,int calls) {
        if (getLeft()!=l || getTop()!=t || getRight()!=r || getBottom()!=b || writes!=calls)
            throw new AssertionError("bounds, order or dispatch mismatch");
    }
    public static void main(String[] args) {
        var random=new Random(712L);
        for (int i=0;i<10000;i++) {
            int l=random.nextInt(),t=random.nextInt(),r=random.nextInt(),b=random.nextInt();
            var place=new BoundsCheck(l,t,r,b);
            place.verify(l,t,r,b,0);
            place.setPos(r,b,l,t);
            place.verify(r,b,l,t,1);
        }
        System.out.println("PASS 10000 spawn constructors and updates including override calls");
    }
}

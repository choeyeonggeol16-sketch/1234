package l1j.server.server.model.item.collection.loader;
import l1j.server.server.model.item.collection.CollectionObject;
public final class CollectionSystemLoader {
    static final CollectionSystemLoader SINGLETON=new CollectionSystemLoader();
    public static final StringBuilder calls=new StringBuilder();
    public static CollectionSystemLoader getInstance(){return SINGLETON;}
    public CollectionObject get(String name){
        calls.append("get[").append(name).append("]");
        if("user".equals(name)||"user name".equals(name))return new CollectionObject();
        return null;
    }
}

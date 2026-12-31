package nz.co.fernwork.crm.shared.web;

/**
 * The page a list endpoint was asked for. Controllers validate the request parameters (page from 1,
 * pageSize 1 to 100, default 20) before building it.
 */
public record PageParams(int page, int pageSize) {

    public static final String DEFAULT_PAGE = "1";
    public static final String DEFAULT_PAGE_SIZE = "20";
    public static final int MAX_PAGE_SIZE = 100;

    public int offset() {
        return (page - 1) * pageSize;
    }
}

package com.xyrlsz.xcimocob.manager;

import com.xyrlsz.xcimocob.component.AppGetter;
import com.xyrlsz.xcimocob.model.JsSource;
import com.xyrlsz.xcimocob.model.Source;
import com.xyrlsz.xcimocob.model.Source_;
import com.xyrlsz.xcimocob.parser.MangaParser;
import com.xyrlsz.xcimocob.source.Locality;
import com.xyrlsz.xcimocob.source.Null;
import com.xyrlsz.xcimocob.source.js.JsMangaParser;
import com.xyrlsz.xcimocob.utils.ThreadPoolManager;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import io.objectbox.Box;
import io.objectbox.BoxStore;
import io.objectbox.query.Query;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import okhttp3.Headers;

/**
 * Created by Hiroshi on 2016/8/11.
 */
public class SourceManager {

    private static volatile SourceManager mInstance;

    private final Box<Source> mSourceBox;
    private final AppGetter mGetter;
    private final ConcurrentHashMap<Integer, MangaParser> mParserArray = new ConcurrentHashMap<>();

    private SourceManager(AppGetter getter) {
        mGetter = getter;
        BoxStore boxStore = getter.getAppInstance().getBoxStore();
        mSourceBox = boxStore.boxFor(Source.class);
    }

    public static SourceManager getInstance(AppGetter getter) {
        if (mInstance == null) {
            synchronized (SourceManager.class) {
                if (mInstance == null) {
                    mInstance = new SourceManager(getter);
                }
            }
        }
        return mInstance;
    }

    // 3. 修改：使用 ObjectBox Query 查询，包装在 Observable 中
    public Observable<List<Source>> list() {
        return Observable.fromCallable(() -> {
            try (Query<Source> query = mSourceBox.query()
                    .order(Source_.type)
                    .build()) {
                return query.find();
            }
        }).subscribeOn(Schedulers.io());
    }

    public Observable<List<Source>> listEnableInRx() {
        return Observable.fromCallable(() -> {
            try (Query<Source> query = mSourceBox.query()
                    .equal(Source_.enable, true)
                    .order(Source_.type)
                    .build()) {
                return query.find();
            }
        }).subscribeOn(Schedulers.io());
    }

    public List<Source> listEnable() {
        try (Query<Source> query = mSourceBox.query()
                .equal(Source_.enable, true)
                .order(Source_.type)
                .build()) {
            return query.find();
        }
    }

    // 4. 修改：load 方法。ObjectBox 没有直接的 unique 方法，使用 findFirst
    public Source load(int type) {
        Source res;
        try (Query<Source> query = mSourceBox.query()
                .equal(Source_.type, type)
                .build()) {
            res = query.findFirst();
        }
        return Objects.requireNonNullElseGet(res, Source::new);
    }

    // 5. 修改：CRUD 操作
    public long insert(Source source) {
        long id = mSourceBox.put(source);
        syncJsSourceEnable(source);
        return id;
    }

    public void update(Source source) {
        mSourceBox.put(source);
        syncJsSourceEnable(source);
    }

    private void syncJsSourceEnable(Source source) {
        JsSourceManager jsSourceManager = JsSourceManager.getInstance(mGetter);
        JsSource jsSource = jsSourceManager.loadByType(source.getType());
        if (jsSource != null && jsSource.isEnable() != source.getEnable()) {
            jsSource.setEnable(source.getEnable());
            jsSourceManager.put(jsSource);
        }
    }

    /** 清空解析器缓存（JS 源更新/启用/禁用后调用，使新配置生效）。 */
    public void clearParserCache() {
        mParserArray.clear();
    }

    /** 清理旧解析器并在后台并行预热当前启用的漫画源。 */
    public void refreshParserCache() {
        clearParserCache();
        init();
    }

    /** 后台并行预热所有启用的漫画源解析器。 */
    public void init() {
        ThreadPoolManager.getInstance().getComputeExecutor().execute(() -> {
            for (Source source : listEnable()) {
                ThreadPoolManager.getInstance().getComputeExecutor().execute(() -> {
                    try {
                        getParser(source.getType());
                    } catch (Throwable t) {
                        android.util.Log.w("SourceManager", "init source failed: " + source.getType(), t);
                    }
                });
            }
        });
    }

    // 6. 解析器管理：优先启用状态的 JS 源（覆盖内置），否则回退到内置实现
    public MangaParser getParser(int type) {
        MangaParser parser = mParserArray.get(type);
        if (parser == null) {
            MangaParser created;
            if (type == Locality.TYPE) {
                // 本地漫画源（非网络源），保持内置
                created = new Locality();
            } else {
                // 网络漫画源统一由 JS 源提供；无对应 JS 源时回退到空实现
                JsSource js = JsSourceManager.getInstance(mGetter).loadEnabledByType(type);
                created = (js != null) ? new JsMangaParser(js) : new Null();
            }
            parser = mParserArray.putIfAbsent(type, created);
            if (parser == null) {
                parser = created;
            }
        }
        return parser;
    }

    // 内部类保持不变
    public class TitleGetter {
        public String getTitle(int type) {
            return getParser(type).getTitle();
        }
    }

    public class HeaderGetter {
        public Headers getHeader(int type) {
            return getParser(type).getHeader();
        }
    }
}
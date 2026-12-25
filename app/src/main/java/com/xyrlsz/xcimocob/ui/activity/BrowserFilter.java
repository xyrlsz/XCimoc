package com.xyrlsz.xcimocob.ui.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import com.xyrlsz.xcimocob.R;
import com.xyrlsz.xcimocob.manager.SourceManager;
import com.xyrlsz.xcimocob.model.Source;
import com.xyrlsz.xcimocob.utils.HintUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class BrowserFilter extends BaseActivity {
    public static final String URL_KEY = "url";
    private static final String TAG = "BrowserFilter";

    @Override
    protected int getLayoutRes() {
        return R.layout.activity_browser_filter;
    }

    @Override
    protected String getDefaultTitle() {
        return "jumping...";
    }

//    private Parser parser;
//    private SourceManager mSourceManager;

    public void openDetailActivity(int source, String comicId) {
        Intent intent = DetailActivity.createIntent(this, null, source, comicId);
        startActivity(intent);
    }

//    public void openReaderActivity(int source,String comicId) {
//        Intent intent = DetailActivity.createIntent(this, null, source, comicId);
//        startActivity(intent);
//    }

    private List<Integer> registUrlListener() {
        // Source is the authoritative store for enable state.
        List<Integer> list = new ArrayList<>();
        for (Source source : SourceManager.getInstance(this).listEnable()) {
            list.add(source.getType());
        }
        return list;
    }

    private void openReader(Uri uri) {
        List<Integer> sourceTypes = registUrlListener();
        String host = uri.getHost();
        String path = uri.getPath();
        Log.i(TAG, "Resolving URL host=" + host + ", path=" + path
                + ", enabledSourceTypes=" + sourceTypes);
        boolean hostMatched = false;
        boolean cidResolved = false;
        try {
            SourceManager mSourceManager = SourceManager.getInstance(this);
            String comicId;

            for (int i : sourceTypes) {
                boolean isHere = mSourceManager.getParser(i).isHere(uri);
                if (!isHere) {
                    continue;
                }
                hostMatched = true;
                comicId = mSourceManager.getParser(i).getComicId(uri);
                if (comicId != null) {
                    cidResolved = true;
                    Log.i(TAG, "Matched source type=" + i + ", cid=" + comicId);
                    openDetailActivity(i, comicId);
                } else {
                    Log.w(TAG, "Source host matched but CID was not extracted; source type=" + i);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to resolve comic URL host=" + host + ", path=" + path, e);
        }
        if (!hostMatched) {
            Log.w(TAG, "No enabled source matched URL host=" + host);
        } else if (!cidResolved) {
            Log.w(TAG, "A source matched the URL host, but no CID was resolved");
        }

    }

    private void openReaderByIntent(Intent intent) {
        String action = intent.getAction();
        String type = intent.getType();

        //来自url
        if (Intent.ACTION_VIEW.equals(action)) {
            Uri uri = intent.getData();
            if (uri != null) {
                openReader(uri);
            } else {
                HintUtils.showToast(this, "url不合法");
            }
        }

        // 来自输入链接
        else if (intent.hasExtra(URL_KEY)) {
            String url = intent.getStringExtra(URL_KEY);
            openReader(Uri.parse(url));
        }

        //来自分享
        else if (Intent.ACTION_SEND.equals(action) && "text/plain".equals(type)) {
            try {
                // 使用正则表达式匹配URL
                String sharedText = intent.getStringExtra(Intent.EXTRA_TEXT);
                Pattern pattern = Pattern.compile("(https?://[\\w\\-./?#&=]+)");
                Matcher matcher = null;
                if (sharedText != null) {
                    matcher = pattern.matcher(sharedText);
                }
                if (matcher != null && matcher.find()) {
                    String url = matcher.group(1);
                    openReader(Uri.parse(url));
                }
            } catch (Exception ex) {
                HintUtils.showToast(this, "url不合法");
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_browser_filter);

        openReaderByIntent(getIntent());

        finish();
    }
}

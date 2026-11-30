package org.hwyl.sexytopo.control.io.thirdparty.survex;

import android.content.Context;
import java.io.IOException;
import org.hwyl.sexytopo.R;
import org.hwyl.sexytopo.control.io.SurveyFile;
import org.hwyl.sexytopo.control.io.thirdparty.survextherion.SurvexTherionFormat;
import org.hwyl.sexytopo.control.io.translation.Exporter;
import org.hwyl.sexytopo.model.survey.Survey;

public class SurvexExporter extends Exporter {

    @Override
    public void run(Context context, Survey survey) throws IOException {
        SurveyFile.SurveyFileType svxType =
                new SurveyFile.SurveyFileType(getFileExtension(), getMimeType());
        getOutputFile(svxType)
                .save(
                        context,
                        SurvexFormat.getInstance()
                                .getContent(survey, SurvexTherionFormat.getVersionInfo(context)));

        if (SurvexFormat.getInstance().hasNonDefaultDirections(survey)) {
            SurveyFile.SurveyFileType especType =
                    new SurveyFile.SurveyFileType(
                            SurvexConstants.ESPEC_EXTENSION, SurvexConstants.ESPEC_MIME_TYPE);
            getOutputFile(especType)
                    .save(context, SurvexFormat.getInstance().getEspecContent(survey));
        }
    }

    public String getFileExtension() {
        return SurvexConstants.SVX_EXTENSION;
    }

    @Override
    public String getExportTypeName(Context context) {
        return context.getString(R.string.third_party_survex);
    }

    public String getMimeType() {
        return SurvexConstants.SVX_MIME_TYPE;
    }

    @Override
    public String getExportDirectoryName() {
        return "survex";
    }
}

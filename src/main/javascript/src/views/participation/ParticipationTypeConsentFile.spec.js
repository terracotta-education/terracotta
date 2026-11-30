import { describe, expect, it, vi, beforeEach, afterEach } from "vitest";

const push = vi.fn();

vi.mock("vue-router", () => ({
  useRouter: () => ({
    push
  })
}));

vi.mock("sweetalert2", () => ({
  default: {
    fire: vi.fn().mockResolvedValue({})
  }
}));

vi.mock("@/services", () => ({
  consentService: {
    create: vi.fn(),
    getConsentFile: vi.fn()
  }
}));

import { createPinia, setActivePinia } from "pinia";
import Swal from "sweetalert2";
import { mountComponent } from "@/test-utils/mount";
import ParticipationTypeConsentFile from "./ParticipationTypeConsentFile.vue";
import { consentService } from "@/services";
import { navigation as navigationModule } from "@/store/navigation.module";
import { configuration as configurationModule } from "@/store/configuration.module";

const makeFile = (name = "consent.pdf", type = "application/pdf") =>
  new File(["x".repeat(10)], name, { type });

const flush = () => new Promise(resolve => setTimeout(resolve));

// The view nests FileDropZone, which renders its own "Upload PDF" VBtn, so
// findComponent({ name: "VBtn" }) would grab that one instead of "Next".
const findNextButton = wrapper =>
  wrapper
    .findAllComponents({ name: "VBtn" })
    .find(button => button.text().trim() === "Next");

describe("ParticipationTypeConsentFile", () => {
  beforeEach(() => {
    push.mockClear();
    Swal.fire.mockClear();
    consentService.create.mockReset();
    consentService.getConsentFile.mockReset();
  });

  const mountView = (experimentOverrides = {}, configureStores) => {
    const pinia = createPinia();
    setActivePinia(pinia);

    // NOTE: icsFileUrl reads configurations.value.icsTemplateUrl with no
    // optional chaining, so it throws while configurations is still null
    // (the store's default state before configuration.retrieve() resolves).
    // Seed an empty object so the component can render in tests; this is a
    // real bug in the source, flagged separately, not fixed here.
    configurationModule().configurations = {};

    // Any store state needed before mount must be set against this same
    // pinia instance (not one left active by a previous test).
    if (configureStores) {
      configureStores();
    }

    return mountComponent(
      ParticipationTypeConsentFile,
      {
        pinia,
        props: {
          experiment: {
            experimentId: 1,
            conditions: [],
            ...experimentOverrides
          }
        },
        global: {
          stubs: {
            VuePdfEmbed: true
          }
        }
      }
    );
  };

  it("disables Next when no file has been uploaded", () => {
    const wrapper = mountView();

    const button = findNextButton(wrapper);
    expect(button.props("disabled")).toBe(true);
  });

  it("enables Next once a pdf is dropped", async () => {
    const wrapper = mountView();

    const file = makeFile();
    await wrapper.find(".drop-zone").trigger("drop", {
      dataTransfer: { files: [file] }
    });
    await flush();

    const button = findNextButton(wrapper);
    expect(button.props("disabled")).toBe(false);
  });

  it("saves the consent file and navigates to the single-condition summary page", async () => {
    consentService.create.mockResolvedValue({ status: 200 });

    const wrapper = mountView({ conditions: [{ conditionId: 1 }] });

    const file = makeFile();
    await wrapper.find(".drop-zone").trigger("drop", {
      dataTransfer: { files: [file] }
    });
    await flush();

    const button = findNextButton(wrapper);
    await button.trigger("click");
    await flush();

    expect(consentService.create).toHaveBeenCalledWith(
      1,
      file,
      expect.any(String)
    );
    expect(push).toHaveBeenCalledWith({
      name: "ParticipationSummary",
      params: { experiment: 1 }
    });
  });

  it("navigates to ParticipationDistribution for multi-condition experiments", async () => {
    consentService.create.mockResolvedValue({ status: 200 });

    const wrapper = mountView({
      conditions: [{ conditionId: 1 }, { conditionId: 2 }]
    });

    const file = makeFile();
    await wrapper.find(".drop-zone").trigger("drop", {
      dataTransfer: { files: [file] }
    });
    await flush();

    await findNextButton(wrapper).trigger("click");
    await flush();

    expect(push).toHaveBeenCalledWith({
      name: "ParticipationDistribution",
      params: { experiment: 1 }
    });
  });

  it("shows an error dialog and does not navigate when the upload fails", async () => {
    consentService.create.mockRejectedValue(new Error("upload failed"));

    const wrapper = mountView();

    const file = makeFile();
    await wrapper.find(".drop-zone").trigger("drop", {
      dataTransfer: { files: [file] }
    });
    await flush();

    await findNextButton(wrapper).trigger("click");
    await flush();

    expect(Swal.fire).toHaveBeenCalledWith(
      expect.objectContaining({
        text: expect.stringContaining("upload failed"),
        icon: "error"
      })
    );
    expect(push).not.toHaveBeenCalled();
  });

  describe("previewing the consent file", () => {
    const dropZoneOf = wrapper => wrapper.findComponent({ name: "FileDropZone" });

    it("reads a newly dropped file and previews it", async () => {
      const wrapper = mountView();
      const dropZone = dropZoneOf(wrapper);

      dropZone.vm.$emit("update", makeFile());
      dropZone.vm.$emit("new-upload", true);
      dropZone.vm.$emit("display-file", true);
      await vi.waitFor(() => expect(wrapper.findComponent({ name: "VuePdfEmbed" }).exists()).toBe(true));

      expect(wrapper.findComponent({ name: "VuePdfEmbed" }).attributes("source")).toMatch(/^data:application\/pdf;base64,/);
    });

    it("previews an already saved file as it is, without reading it", async () => {
      const readAsDataURL = vi.spyOn(FileReader.prototype, "readAsDataURL");
      const wrapper = mountView();
      const dropZone = dropZoneOf(wrapper);

      dropZone.vm.$emit("update", "https://files.example.com/consent.pdf");
      dropZone.vm.$emit("new-upload", false);
      dropZone.vm.$emit("display-file", true);
      await flush();

      expect(readAsDataURL).not.toHaveBeenCalled();
      expect(wrapper.findComponent({ name: "VuePdfEmbed" }).attributes("source")).toBe("https://files.example.com/consent.pdf");
      readAsDataURL.mockRestore();
    });

    it("hides the preview again", async () => {
      const wrapper = mountView();
      const dropZone = dropZoneOf(wrapper);

      dropZone.vm.$emit("update", "https://files.example.com/consent.pdf");
      dropZone.vm.$emit("new-upload", false);
      dropZone.vm.$emit("display-file", true);
      await flush();
      expect(wrapper.findComponent({ name: "VuePdfEmbed" }).exists()).toBe(true);

      dropZone.vm.$emit("display-file", false);
      await flush();

      expect(wrapper.findComponent({ name: "VuePdfEmbed" }).exists()).toBe(false);
    });
  });

  describe("when the dropped file can't be read for the preview", () => {
    const failingReader = readerError => class {
      constructor() {
        this.error = readerError;
      }

      readAsDataURL() {
        setTimeout(() => this.onerror(new Event("error")));
      }
    };

    const dropAndPreview = async wrapper => {
      const dropZone = wrapper.findComponent({ name: "FileDropZone" });

      dropZone.vm.$emit("update", makeFile());
      dropZone.vm.$emit("new-upload", true);
      dropZone.vm.$emit("display-file", true);
      await flush();
      await flush();
    };

    let consoleError;

    beforeEach(() => {
      consoleError = vi.spyOn(console, "error").mockImplementation(() => {});
    });

    afterEach(() => {
      consoleError.mockRestore();
      vi.unstubAllGlobals();
    });

    it("logs the reader's own error and shows no preview", async () => {
      const readerError = new DOMException("The file could not be read", "NotReadableError");
      vi.stubGlobal("FileReader", failingReader(readerError));
      const wrapper = mountView();

      await dropAndPreview(wrapper);

      expect(consoleError).toHaveBeenCalledWith("ParticipationTypeConsentFile/getPdfForDisplay | catch", readerError);
      expect(wrapper.findComponent({ name: "VuePdfEmbed" }).exists()).toBe(false);
    });

    it("logs an Error when the reader doesn't give one", async () => {
      vi.stubGlobal("FileReader", failingReader(null));
      const wrapper = mountView();

      await dropAndPreview(wrapper);

      const [, error] = consoleError.mock.calls.find(([message]) => message === "ParticipationTypeConsentFile/getPdfForDisplay | catch");
      expect(error).toBeInstanceOf(Error);
      expect(error.message).toBe("Couldn't read the consent file");
    });
  });

  it("downloads and displays the existing consent file when in edit mode", async () => {
    consentService.getConsentFile.mockResolvedValue({
      status: 200,
      base: "base64data"
    });

    const wrapper = mountView({}, () => {
      navigationModule().editMode = {
        callerPage: { name: "ExperimentSummary" }
      };
    });
    await flush();
    await wrapper.vm.$nextTick();

    expect(consentService.getConsentFile).toHaveBeenCalledWith(1);
    expect(wrapper.find(".drop-zone__uploaded").exists()).toBe(true);
  });

  it("shows the saved consent file's name when editing", async () => {
    consentService.getConsentFile.mockResolvedValue({
      status: 200,
      base: "base64data"
    });

    const wrapper = mountView({ consent: { title: "Informed consent", fileName: "xyz.pdf" } }, () => {
      navigationModule().editMode = {
        callerPage: { name: "ExperimentSummary" }
      };
    });
    await flush();
    await wrapper.vm.$nextTick();

    expect(wrapper.find(".drop-zone__uploaded strong").text()).toBe("xyz.pdf");
  });

  it("does not download an existing file for a brand-new experiment", () => {
    mountView();

    expect(consentService.getConsentFile).not.toHaveBeenCalled();
  });

  it("renders the ics template download link from configuration", () => {
    const wrapper = mountView();

    const configurationStore = configurationModule();
    configurationStore.configurations = {
      icsTemplateUrl: "https://example.com/template.docx"
    };

    return wrapper.vm.$nextTick().then(() => {
      const link = wrapper.find("a[download]");
      expect(link.attributes("href")).toBe(
        "https://example.com/template.docx"
      );
    });
  });

  it("saveExit goes Home without uploading when there's no new file and no page to return to", async () => {
    const wrapper = mountView();

    wrapper.findComponent({ name: "FileDropZone" }).vm.$emit("new-upload", false);
    wrapper.vm.saveExit();
    await flush();

    expect(consentService.create).not.toHaveBeenCalled();
    expect(push).toHaveBeenCalledWith({
      name: "Home",
      params: { experiment: 1 }
    });
  });

  it("treats an experiment without a conditions list as having several", async () => {
    consentService.create.mockResolvedValue({ status: 200 });

    const wrapper = mountView({ conditions: undefined });

    await wrapper.find(".drop-zone").trigger("drop", {
      dataTransfer: { files: [makeFile()] }
    });
    await flush();
    await findNextButton(wrapper).trigger("click");
    await flush();

    expect(push).toHaveBeenCalledWith({
      name: "ParticipationDistribution",
      params: { experiment: 1 }
    });
  });

  it("saveExit saves the consent file and pushes to the save/exit page", async () => {
    consentService.create.mockResolvedValue({ status: 200 });

    const wrapper = mountView({}, () => {
      navigationModule().editMode = {
        callerPage: { name: "ExperimentSummary" }
      };
    });

    const file = makeFile();
    await wrapper.find(".drop-zone").trigger("drop", {
      dataTransfer: { files: [file] }
    });
    await flush();

    wrapper.vm.saveExit();
    await flush();

    expect(push).toHaveBeenCalledWith({
      name: "ExperimentSummary",
      params: { experiment: 1 }
    });
  });
});

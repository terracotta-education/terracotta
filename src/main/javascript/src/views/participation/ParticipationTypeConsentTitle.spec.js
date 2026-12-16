import { describe, expect, it, vi, beforeEach } from "vitest";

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
  experimentService: {
    update: vi.fn()
  }
}));

import { flushPromises } from "@vue/test-utils";
import Swal from "sweetalert2";
import { experimentService } from "@/services";
import { mountComponent } from "@/test-utils/mount";
import ParticipationTypeConsentTitle from "./ParticipationTypeConsentTitle.vue";
import { consent as consentModule } from "@/store/consent.module";
import { navigation as navigationModule } from "@/store/navigation.module";
import { configuration as configurationModule } from "@/store/configuration.module";

describe("ParticipationTypeConsentTitle", () => {
  beforeEach(() => {
    push.mockClear();
    Swal.fire.mockClear();
    experimentService.update.mockReset();
  });

  it("renders the intro copy with the default LMS title", () => {
    const wrapper = mountComponent(ParticipationTypeConsentTitle, {
      props: { experiment: { experimentId: 1 } }
    });

    expect(wrapper.text()).toContain("in LMS and will be the way");
  });

  it("uses the configured lmsTitle when available", () => {
    const wrapper = mountComponent(ParticipationTypeConsentTitle, {
      props: { experiment: { experimentId: 1 } }
    });

    const configurationStore = configurationModule();
    configurationStore.configurations = { lmsTitle: "Canvas" };

    return wrapper.vm.$nextTick().then(() => {
      expect(wrapper.text()).toContain("in Canvas and will be the way");
    });
  });

  it("prefills the title from the experiment's consent when present", () => {
    const wrapper = mountComponent(ParticipationTypeConsentTitle, {
      props: {
        experiment: {
          experimentId: 1,
          consent: { title: "Existing title" }
        }
      }
    });

    const field = wrapper.findComponent({ name: "VTextField" });
    expect(field.props("modelValue")).toBe("Existing title");
  });

  it("defaults the Next button to disabled with an empty title", () => {
    const wrapper = mountComponent(ParticipationTypeConsentTitle, {
      props: { experiment: { experimentId: 1 } }
    });

    const button = wrapper.findComponent({ name: "VBtn" });
    expect(button.props("disabled")).toBe(true);
  });

  it("typing a title enables Next and updates the consent store", async () => {
    const wrapper = mountComponent(ParticipationTypeConsentTitle, {
      props: { experiment: { experimentId: 1 } }
    });

    const field = wrapper.findComponent({ name: "VTextField" });
    await field.setValue("My Study Consent");

    const consentStore = consentModule();
    expect(consentStore.title).toBe("My Study Consent");

    const button = wrapper.findComponent({ name: "VBtn" });
    expect(button.props("disabled")).toBe(false);
  });

  it("disables Next when the title is only whitespace", async () => {
    const wrapper = mountComponent(ParticipationTypeConsentTitle, {
      props: { experiment: { experimentId: 1 } }
    });

    const field = wrapper.findComponent({ name: "VTextField" });
    await field.setValue("   ");

    const button = wrapper.findComponent({ name: "VBtn" });
    expect(button.props("disabled")).toBe(true);
  });

  it("disables Next when the title is over 255 characters", async () => {
    const wrapper = mountComponent(ParticipationTypeConsentTitle, {
      props: { experiment: { experimentId: 1 } }
    });

    const field = wrapper.findComponent({ name: "VTextField" });
    await field.setValue("a".repeat(256));

    const button = wrapper.findComponent({ name: "VBtn" });
    expect(button.props("disabled")).toBe(true);
  });

  it("submitting the form navigates to ParticipationTypeConsentFile", async () => {
    const wrapper = mountComponent(ParticipationTypeConsentTitle, {
      props: { experiment: { experimentId: 9 } }
    });

    const field = wrapper.findComponent({ name: "VTextField" });
    await field.setValue("My Study Consent");

    await wrapper.find("form").trigger("submit");

    expect(push).toHaveBeenCalledWith({
      name: "ParticipationTypeConsentFile",
      params: { experiment: 9 }
    });
  });

  it("saveExit navigates to Home by default", () => {
    const wrapper = mountComponent(ParticipationTypeConsentTitle, {
      props: { experiment: { experimentId: 9 } }
    });

    wrapper.vm.saveExit();

    expect(push).toHaveBeenCalledWith({
      name: "Home",
      params: { experiment: 9 }
    });
  });

  it("saveExit navigates to the edit mode's caller page when set", () => {
    const wrapper = mountComponent(ParticipationTypeConsentTitle, {
      props: { experiment: { experimentId: 9 } }
    });

    const navigationStore = navigationModule();
    navigationStore.editMode = { callerPage: { name: "ExperimentSummary" } };

    wrapper.vm.saveExit();

    expect(push).toHaveBeenCalledWith({
      name: "ExperimentSummary",
      params: { experiment: 9 }
    });
  });

  describe("display consent page to students who have not yet responded", () => {
    const toggle = wrapper => wrapper.findComponent({ name: "VSwitch" });

    it("is off for an experiment that hasn't turned it on", () => {
      const wrapper = mountComponent(ParticipationTypeConsentTitle, {
        props: { experiment: { experimentId: 1 } }
      });

      expect(toggle(wrapper).props("label")).toBe("Redirect students to the consent assignment if they have not consented before accessing an experimentally manipulated assignment.");
      expect(toggle(wrapper).props("modelValue")).toBe(false);
    });

    it("explains what enabling and disabling it does", () => {
      const wrapper = mountComponent(ParticipationTypeConsentTitle, {
        props: { experiment: { experimentId: 1 } }
      });
      const tooltip = wrapper.findComponent({ name: "VTooltip" });

      expect(wrapper.find(".show-consent-to-pending-help").exists()).toBe(true);
      expect(tooltip.exists()).toBe(true);
      expect(tooltip.props("location")).toBe("top");
    });

    it("is on for an experiment that turned it on", () => {
      const wrapper = mountComponent(ParticipationTypeConsentTitle, {
        props: { experiment: { experimentId: 1, showConsentToPending: true } }
      });

      expect(toggle(wrapper).props("modelValue")).toBe(true);
    });

    it("isn't saved when it wasn't changed", async () => {
      const wrapper = mountComponent(ParticipationTypeConsentTitle, {
        props: { experiment: { experimentId: 9, consent: { title: "Consent" } } }
      });

      await wrapper.find("form").trigger("submit");
      await flushPromises();

      expect(experimentService.update).not.toHaveBeenCalled();
      expect(push).toHaveBeenCalledWith({ name: "ParticipationTypeConsentFile", params: { experiment: 9 } });
    });

    it("is saved on the experiment when changed, before going on", async () => {
      experimentService.update.mockResolvedValue({ status: 200 });
      const experiment = { experimentId: 9, title: "Study", consent: { title: "Consent" } };
      const wrapper = mountComponent(ParticipationTypeConsentTitle, {
        props: { experiment }
      });

      await toggle(wrapper).vm.$emit("update:modelValue", true);
      await wrapper.find("form").trigger("submit");
      await flushPromises();

      expect(experimentService.update).toHaveBeenCalledWith({ ...experiment, showConsentToPending: true });
      expect(push).toHaveBeenCalledWith({ name: "ParticipationTypeConsentFile", params: { experiment: 9 } });
    });

    it("is saved by save and exit too", async () => {
      experimentService.update.mockResolvedValue({ status: 200 });
      const wrapper = mountComponent(ParticipationTypeConsentTitle, {
        props: { experiment: { experimentId: 9, showConsentToPending: true } }
      });

      await toggle(wrapper).vm.$emit("update:modelValue", false);
      wrapper.vm.saveExit();
      await flushPromises();

      expect(experimentService.update).toHaveBeenCalledWith(expect.objectContaining({ showConsentToPending: false }));
      expect(push).toHaveBeenCalledWith({ name: "Home", params: { experiment: 9 } });
    });

    it("stays on the page with an error when it couldn't be saved", async () => {
      experimentService.update.mockResolvedValue({ status: 500 });
      const wrapper = mountComponent(ParticipationTypeConsentTitle, {
        props: { experiment: { experimentId: 9, consent: { title: "Consent" } } }
      });

      await toggle(wrapper).vm.$emit("update:modelValue", true);
      await wrapper.find("form").trigger("submit");
      await flushPromises();

      expect(Swal.fire).toHaveBeenCalledWith(expect.objectContaining({ icon: "error" }));
      expect(push).not.toHaveBeenCalled();
    });
  });
});

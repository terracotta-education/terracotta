<template>
  <div>
    <h1>Create a title for your consent assignment</h1>

    <p>
      This will create an <strong>unpublished consent assignment</strong> in
      {{ lmsTitle }} and will be the way your students will read, review and
      sign your study's informed consent. The consent assignment will be a
      prerequisite for your first study treatment assignments.
    </p>

    <form
      v-if="experiment && consent"
      class="my-5"
      @submit.prevent="saveTitle('ParticipationTypeConsentFile')"
    >
      <v-text-field
        v-model="title"
        :rules="rules"
        label="Assignment title"
        placeholder="e.g. Lorem ipsum"
        autofocus
        variant="outlined"
        required
      />

      <v-switch
        v-model="showConsentToPending"
        :ripple="false"
        :label="SHOW_CONSENT_TO_PENDING_LABEL"
        inset
      >
        <template #label>
          {{ SHOW_CONSENT_TO_PENDING_LABEL }}
          <v-tooltip
            location="top"
            content-class="tool-tip-content"
            max-width="400"
          >
            <template #activator="{ props: tooltipProps }">
              <!-- inside the label: stop the click, so opening the help doesn't flip the switch -->
              <v-icon
                v-bind="tooltipProps"
                class="ml-1 show-consent-to-pending-help"
                color="primary"
                size="small"
                tabindex="0"
                aria-label="About redirecting students to the consent assignment"
                @click.stop.prevent
              >
                mdi-information-outline
              </v-icon>
            </template>
            <div class="tool-tip-content-body">
              <p
                v-for="paragraph in SHOW_CONSENT_TO_PENDING_HELP"
                :key="paragraph"
              >
                {{ paragraph }}
              </p>
            </div>
          </v-tooltip>
        </template>
      </v-switch>

      <v-btn
        :disabled="!title || !title.trim() || title.length > 255"
        elevation="0"
        color="primary"
        class="mr-4"
        type="submit"
      >
        Next
      </v-btn>
    </form>

    <v-card
      class="mt-10 pt-5 px-5 mx-auto rounded-lg note-card"
      variant="flat"
    >
      <p>
        <strong>Note:</strong>
        Once the assignment is created, you won't be able to change the title.
      </p>
    </v-card>
  </div>
</template>

<script setup>
import { ref, computed } from "vue";
import { useRouter } from "vue-router";
import Swal from "sweetalert2";

import { consent as consentModule } from "@/store/consent.module";
import { navigation as navigationModule } from "@/store/navigation.module";
import { configuration as configurationModule } from "@/store/configuration.module";
import { experiment as experimentModule } from "@/store/experiment.module";

defineOptions({
  name: "ParticipationTypeConsentTitle"
});

const props = defineProps({
  experiment: {
    type: Object,
    required: true
  }
});

const router = useRouter();

const consentStore = consentModule();
const navigationStore = navigationModule();
const configurationStore = configurationModule();
const experimentStore = experimentModule();

const titleProxy = ref("");

const SHOW_CONSENT_TO_PENDING_LABEL = "Redirect students to the consent assignment if they have not consented before accessing an experimentally manipulated assignment.";
const SHOW_CONSENT_TO_PENDING_HELP = [
  "When enabled, students who attempt to access an experimentally manipulated assignment without having first consented will be redirected to the consent assignment.",
  "When disabled, students may access experimentally manipulated assignments without first consenting. They will automatically be recorded as non-consenting participants and will not be able to provide consent at a later time."
];

// off unless the instructor turned it on: an assignment launched by a student who hasn't answered
// the consent form shows them the form first
const savedShowConsentToPending = computed(() => props.experiment?.showConsentToPending === true);
const showConsentToPending = ref(savedShowConsentToPending.value);

const rules = [
  value => value && !!value.trim() || "Title is required",
  value => (value || "").length <= 255 || "A maximum of 255 characters is allowed"
];

const consent = computed(() => {
  return consentStore.consent;
});

const editMode = computed(() => {
  return navigationStore.editMode;
});

const configurations = computed(() => {
  return configurationStore.configurations;
});

const getSaveExitPage = computed(() => {
  return editMode.value?.callerPage?.name || "Home";
});

const title = computed({
  get() {
    if (titleProxy.value !== "") {
      return titleProxy.value;
    }

    return props.experiment?.consent?.title || consent.value?.title || "";
  },

  set(value) {
    titleProxy.value = value;
    consentStore.setConsentTitle(value);
  }
});

const lmsTitle = computed(() => {
  return configurations.value?.lmsTitle || "LMS";
});

// saved on the experiment, only when it changed
const showConsentToPendingChanged = computed(() => showConsentToPending.value !== savedShowConsentToPending.value);

const saveShowConsentToPending = async () => {
  const response = await experimentStore.updateExperiment({
    ...props.experiment,
    showConsentToPending: showConsentToPending.value
  });

  if (response?.status === 200) {
    return true;
  }

  await Swal.fire({
    text: "Error: the consent page setting wasn't saved. Please try again.",
    icon: "error"
  });

  return false;
};

// a failed save stays on this page
const saveTitle = async path => {
  if (showConsentToPendingChanged.value && !await saveShowConsentToPending()) {
    return;
  }

  router.push({
    name: path,
    params: {
      experiment: props.experiment.experimentId
    }
  });
};

const saveExit = () => {
  void saveTitle(getSaveExitPage.value);
};

defineExpose({
  saveExit
});
</script>

<style lang="scss" scoped>
// bg-blue-lighten-5 (a Vuetify color utility class) never generates any CSS in this
// project's build - vite-plugin-vuetify's configFile-based recompile doesn't reach the
// $color-pack-gated utility classes - so set the background directly instead. Same
// gotcha/fix as ExperimentType.vue's .card-warning.
.note-card {
  background-color: map.get($blue, "lighten-5");
}
</style>

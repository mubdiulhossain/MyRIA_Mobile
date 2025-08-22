import cv2
import numpy as np
import bc_main as bc
import od_main as od
#import u_net.lesion_detection as L
import Tools.filters as filters
import os
import traceback
import json

_handler_instance = None

class AndroidPythonHandler:

	def __init__(self, color_map, dl_image_res, num_class):
		try:

			#TODO() when init get the mask and overlay images name from android for global consistency.
			self.rbv_image_name = "bloodVesselMask.png"

			self.od_circle_image_name = "opticCircleMask.png"
			self.od_circle_image_name = "opticCenterMask.png"

			self.lesion_image_prefix = "lesion_output_"

			self.overlay_image_name = "overlay_mask_transparent.png"


			self.target_size_dl = (dl_image_res, dl_image_res)
			self.num_class = num_class

			self.update_mask_color_map(color_map)

		except Exception as e:
			
			self.target_size_dl = (640, 640)
			self.num_class = num_class

			#no need to call update_mask_color_map()
			print(f"Unexpected error __init__: {e}")
			traceback.print_exc()

		#self.lesion_model = L.LesionDetection(self.target_size_dl, self.num_class)
		self.fundus_image = None
		
		print ("AndroidPythonHandler Initiated")
		print ("OS.PATH:", os.path.expanduser('~'))

	def setFundus(self, imagePath) -> bool: #loads the fundus saved by android to memory for further processing. 
		
		if imagePath is None:
			return False

		if not os.path.exists(imagePath):
			return False
		try:
			self.fundus_image = filters.loadImageFromPath(imagePath)
			return (self.fundus_image is not None)

		except Exception as e:
			print(f"Unexpected error setFundus: {e}")
			traceback.print_exc()
			return False
	
	def resize_image(self, resize_factor: float) -> bool: # resizes the image if user wants to resize the image.
		
		if self.fundus_image is None:
			return False

		try:

			new_width = int(self.fundus_image.shape[1] * resize_factor)
			new_height = int(self.fundus_image.shape[0] * resize_factor)

			self.fundus_image = cv2.resize(self.fundus_image, (new_width, new_height), interpolation=cv2.INTER_AREA)
			return True

		except Exception as e:
			print(f"Unexpected error resize_image: {e}")
			traceback.print_exc()
			return False

	def identify_roi(self, threshold_offset = 0.5) -> bool: #region of interest extraction or removing unnecessary black regions

		if self.fundus_image is None:
			return False

		try:
			t, l, b, r   = filters.removeNonROI(self.fundus_image, threshold_offset = threshold_offset)
			self.fundus_image = self.fundus_image[t:b, l:r]
			return True

		except Exception as e:
			print(f"Unexpected error identify_roi: {e}")
			traceback.print_exc()
			return False

	def saveOriginalFundusForAndroid(self, savePath) -> bool:
		# we only need true false cause we have already saved the image by android on android. so we have to save to that exact path and image to replace
		# dont need to return the path, android already have it.
		try:
			if self.fundus_image is None:
				raise ValueError("No fundus image is set yet.")

			saveSuccess = filters.saveImageToPath(self.fundus_image, savePath)

			if not saveSuccess: 
				self.fundus_image = None
			return saveSuccess

		except Exception as e:
			print(f"Unexpected error save_image_for_UI: {e}")
			traceback.print_exc()
			return False

	def apply_RBV_seg(self, rbv_save_folder) -> str:
		
		try:

			if self.fundus_image is None:
				raise ValueError("No fundus image is set yet.")

			segresp = bc.runProcess(self.fundus_image) #TODO() make it more efficient

			segresp = cv2.resize(
				segresp, 
				(self.fundus_image.shape[1], self.fundus_image.shape[0]), 
				interpolation=cv2.INTER_NEAREST
				) #resize back to original image size.

			rbv_save_path = os.path.join(rbv_save_folder, self.rbv_image_name) 

			if not filters.saveImageToPath((255-segresp), rbv_save_path): #inverted for android.
				raise ValueError("Failed to save rbv mask")

			return rbv_save_path

		except Exception as e:
			print(f"Unexpected error apply_RBV_seg: {e}")
			traceback.print_exc()
			return None

	def apply_OD_Loc(self, saveFolder, dl_assists=False) -> str:
		"""
		Process optic disc masks and save them to saveFolder.
		Returns JSON string of saved mask paths: {"opticCircleMask": "...", "opticCenterMask": "..."}
		"""
		saved_masks_path = {}

		if self.fundus_image is None:
			print("apply_OD_Loc: Fundus image not found")
			return json.dumps(saved_masks_path)

		try:
			if dl_assists:
				rgb_fundus = self.fundus_image.copy()
				preprocessed_fundus_image = self.lesion_model.image_preprocess(rgb_fundus)
				od_prediction = self.lesion_model.prediction(preprocessed_fundus_image)[:, :, 3]
				od_prediction = cv2.resize(
					(od_prediction * 255).astype(np.uint8),
					(rgb_fundus.shape[1], rgb_fundus.shape[0]),
					interpolation=cv2.INTER_NEAREST
				)
				od_prediction = cv2.cvtColor(od_prediction, cv2.COLOR_GRAY2RGB)
				rgb_fundus = np.where(od_prediction < 128, rgb_fundus, od_prediction)

			# OD detection
			circles, resizeFactorOD = od.runProcess(self.fundus_image)
			circleMask, centerMask = od.drawODCircle(
				(self.fundus_image.shape[0], self.fundus_image.shape[1]), 
				circles, 
				resizeFactorOD
			)

			# Save masks
			circlePath = os.path.join(saveFolder, "opticCircleMask.png")
			centerPath = os.path.join(saveFolder, "opticCenterMask.png")

			if filters.saveImageToPath(255 - circleMask, circlePath):
				saved_masks_path["opticCircleMask"] = circlePath

			if filters.saveImageToPath(255 - centerMask, centerPath):
				saved_masks_path["opticCenterMask"] = centerPath

		except Exception as e:
			print(f"Unexpected error in apply_OD_Loc: {e}")
			traceback.print_exc()

		return json.dumps(saved_masks_path)

	"""
	def apply_OD_Loc(self, dl_assists = False):
		
		od_loc_collection = dict()
		
		if self.fundus_image is not None:
			
			if dl_assists:
				
				rgb_fundus = self.fundus_image.copy()
				
				preprocessed_fundus_image = self.lesion_model.image_preprocess(rgb_fundus)
				od_prediction             = self.lesion_model.prediction(preprocessed_fundus_image)[:,:,3]
				
				od_prediction  = cv2.resize((od_prediction*255).astype(np.uint8), (rgb_fundus.shape[1], rgb_fundus.shape[0]), interpolation=cv2.INTER_NEAREST)
				od_prediction  = cv2.cvtColor(od_prediction, cv2.COLOR_GRAY2RGB)
				
				rgb_fundus    = np.where(od_prediction<128, rgb_fundus, od_prediction)
				

			else:
				
				rgb_fundus = self.fundus_image
			
			circles, resizeFactorOD = od.runProcess(rgb_fundus)
			circleMask, centerMask  = od.drawODCircle((self.fundus_image.shape[0], self.fundus_image.shape[1]), circles, resizeFactorOD)

			od_loc_collection["opticCircleMask"] = filters.encodeImageToByteArray(255-circleMask)
			od_loc_collection["opticCenterMask"] = filters.encodeImageToByteArray(255-centerMask)
			
		else:
			print('apply_OD_Loc: Fundus image not found')
			
		return od_loc_collection
	"""
	def preprocess_for_tflite(self) -> np.ndarray:
		"""
		Preprocess a fundus image for TFLite UNet model.
		Returns a 1D float32 array ready to write into a ByteBuffer in Kotlin.
		"""
		
		try:
			if self.fundus_image is None:
				raise ValueError("No fundus image is set yet.")

			# Resize image
			img_resized = cv2.resize(self.fundus_image, self.target_size_dl, interpolation=cv2.INTER_LINEAR)

			# Convert to float32
			img_float = img_resized.astype(np.float16) / 255
			#print("img_float max: "+ str(img_float.max()))

			# Add batch dimension
			input_tensor = np.expand_dims(img_float, axis=0)  # Shape: [1, 640, 640, 3]
			# Flatten to 1D float32 array for ByteBuffer

			"""
			print("flat_input shape:", flat_input.shape)

			print("flat_input min:", flat_input.min())
			print("flat_input max:", flat_input.max())
			print("flat_input mean:", flat_input.mean())

			print("flat_input dtype:", flat_input.dtype)
			

			return flat_input
			"""

			return input_tensor.flatten().astype(np.float16)

		except Exception as e:
			print(f"Unexpected error preprocess_for_tflite: {e}")
			traceback.print_exc()
			return None

	def prediction_post_process(self, flattened_pred, lesion_folder) -> str:
		
		saved_masks_path = {}
			
		try:

			if self.fundus_image is None:
				raise ValueError("Fundus image is not set yet.")			

			flattened_pred = np.array(flattened_pred, dtype=np.float32)

			print("flattened_pred shape:", flattened_pred.shape)
			print("flattened_pred max:", flattened_pred.max())
			print("flattened_pred min:", flattened_pred.min())
			print("flattened_pred mean:", flattened_pred.mean())	
			print("flattened_pred dtype:", flattened_pred.dtype)

			pred_from_tflite = flattened_pred.reshape((1, self.target_size_dl[0], self.target_size_dl[1], self.num_class))
			prediction = np.argmax(pred_from_tflite, axis=3)

			print("prediction argmax shape:", prediction.shape)
			print("prediction argmax max:", prediction.max())
			print("prediction argmax min:", prediction.min())
			print("prediction argmax mean:", prediction.mean())	
			print("prediction argmax dtype:", prediction.dtype)

			prediction = filters.to_categorical(prediction, num_classes=self.num_class)

			print("prediction shape:", prediction.shape)
			print("prediction max:", prediction.max())
			print("prediction min:", prediction.min())
			print("prediction mean:", prediction.mean())	
			print("prediction dtype:", prediction.dtype)
			
			prediction = prediction[0] # shape: (640, 640, 6)
			prediction = prediction[:, :, 1:] #ignore bg, shape: (640, 640, 5)


			for i in range(prediction.shape[2]):
				
				each_pred  = cv2.resize(
					(prediction[:,:,i]*255).astype(np.uint8), 
					(self.fundus_image.shape[1], self.fundus_image.shape[0]), 
					interpolation=cv2.INTER_NEAREST
					)
				"""
				print(f"each_pred{i} shape:", each_pred.shape)
				print(f"each_pred{i} max:", each_pred.max())
				print(f"each_pred{i} min:", each_pred.min())
				print(f"each_pred{i} mean:", each_pred.mean())	
				print(f"each_pred{i} dtype:", each_pred.dtype)
				"""
				file_path = os.path.join(lesion_folder, f"{self.lesion_image_prefix}{i}.png") 

				if filters.saveImageToPath((255-each_pred), file_path):
					saved_masks_path[f"{self.lesion_image_prefix}{i}"] = file_path

			return json.dumps(saved_masks_path)
				
		except Exception as e:
			print(f"Unexpected error apply_lesion_seg: {e}")
			traceback.print_exc()
			return json.dumps(saved_masks_path)


	def overlay_masks_on_image(self, mask_paths, overlay_save_folder) -> str:
		
		try:
			if self.fundus_image is None:
				raise ValueError("Fundus image is not set yet.")

			h, w = self.fundus_image.shape[:2]
			# Create transparent overlay (RGBA)
			overlay = np.zeros((h, w, 4), dtype=np.uint8)

			for mask_path in mask_paths:
				try:
					if not os.path.exists(mask_path):
						print(f"{mask_path} not found.")
						continue

					mask_name = os.path.splitext(os.path.basename(mask_path))[0]

					print (mask_name)

					if mask_name not in self.color_map:
						print(f"{mask_name} Color not found")
						continue

					mask = filters.loadImageFromPath(mask_path)

					if mask is None:
						print(f"Could not load mask: {mask_path}")
						continue

					if mask.ndim == 3:
						mask = mask[:, :, 0]

					if overlay.shape[:2] != mask.shape:
						print(f"Size mismatch for {mask_name}: {mask.shape} vs {overlay.shape[:2]}")
						continue

					color = tuple(map(int, self.color_map[mask_name]))

					overlay[mask == 0, :3] = color
					overlay[mask == 0, 3] = 255  # fully opaque

				except Exception as e:
					print(f"Error processing {mask_path} in {mask_paths}: {e}")
					traceback.print_exc()
					continue
				

			overlay_absolute_path = os.path.join(overlay_save_folder, self.overlay_image_name) 

			if not filters.saveImageToPath(overlay, overlay_absolute_path):
				raise ValueError(f"Failed to save overlay to {overlay_absolute_path}")		

			return overlay_absolute_path

		except MemoryError:
			print("Out of memory while generating overlay")
			return None
		except Exception as e:
			print(f"Unexpected error overlay_masks_on_image: {e}")
			traceback.print_exc()
			return None

	def update_mask_color_map(self, color_map) -> bool:

		try:
			self.color_map = {
				str(entry.getKey()): self.android_color_to_rgb(int(entry.getValue()))
				for entry in color_map.entrySet().toArray()
			}
			return True
		except Exception as e:
			self.color_map = {}
			print(f"Unexpected error update_mask_color_map: {e}")
			traceback.print_exc()
			return False

	@staticmethod
	def android_color_to_rgb(color_int):
		if color_int < 0:
			color_int = 2**32 + color_int
		r = (color_int >> 16) & 0xFF
		g = (color_int >> 8) & 0xFF
		b = color_int & 0xFF
		return (r, g, b)

def get_instance(color_map, dl_image_res = 640, num_class = 6): #following singleton pattern
	global _handler_instance
	if _handler_instance is None:
		_handler_instance = AndroidPythonHandler(color_map, dl_image_res, num_class)
	return _handler_instance
"""
def main():
	img_rgb = cv2.cvtColor(cv2.imread(sys.argv[1],1), cv2.COLOR_BGR2RGB)
	imageString = encodeImageToString(img_rgb)

	dictionary = mainPyAndroid(imageString = imageString, imageSeg = False, od_loc = True, lesion = False)

if __name__ == "__main__":
	main()
"""
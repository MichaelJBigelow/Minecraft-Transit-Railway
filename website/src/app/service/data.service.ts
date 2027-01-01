import {Injectable} from "@angular/core";
import {ResourceWrapperDTO} from "../entity/generated/resourceWrapper";
import {HttpClient, HttpErrorResponse} from "@angular/common/http";
import {catchError, EMPTY, Observable} from "rxjs";

@Injectable({providedIn: "root"})
export class DataService {
	private resourceWrapperDTO?: ResourceWrapperDTO;
	/**
	 * Increases when the resource pack is reset or a new one is created, so that answers about the old one can be ignored
	 */
	private packNumber = 0;
	private status: "loading" | "ok" | "error" = "loading";

	constructor(private readonly httpClient: HttpClient) {
		this.sendGetRequest("operation/refresh");
	}

	public update(id?: string) {
		if (this.resourceWrapperDTO) {
			const resourceWrapperDTOCopy: ResourceWrapperDTO = JSON.parse(JSON.stringify(this.resourceWrapperDTO));
			resourceWrapperDTOCopy.minecraftModelResources.length = 0;
			resourceWrapperDTOCopy.minecraftTextureResources.length = 0;
			this.sendPostRequest(`operation/update?${id ? `id=${id}` : ""}`, resourceWrapperDTOCopy, "text/plain");
		}
	}

	public create() {
		this.packNumber++;
		this.resourceWrapperDTO = new ResourceWrapperDTO();
	}

	public reset() {
		this.packNumber++;
		this.resourceWrapperDTO = undefined;
		this.sendGetRequest("upload/reset");
	}

	public preview(openDoors: boolean) {
		this.sendCommand(`operation/preview?doors=${openDoors ? "open" : "close"}`);
	}

	public reload() {
		this.sendGetRequest("operation/force-reload");
	}

	public resumeGame() {
		this.sendCommand("operation/resume-game");
	}

	public export(name: string, description: string) {
		this.sendCommand(`upload/export?name=${encodeURIComponent(name)}&description=${encodeURIComponent(description)}`);
	}

	public vehicles() {
		return this.resourceWrapperDTO?.vehicles ?? [];
	}

	public models() {
		return this.resourceWrapperDTO?.modelResources ?? [];
	}

	public textures() {
		return this.resourceWrapperDTO?.textureResources ?? [];
	}

	public minecraftModelResources() {
		return this.resourceWrapperDTO?.minecraftModelResources ?? [];
	}

	public minecraftTextureResources() {
		return this.resourceWrapperDTO?.minecraftTextureResources ?? [];
	}

	/**
	 * Files from the last upload that could not be read
	 */
	public failedResources() {
		return this.resourceWrapperDTO?.failedResources ?? [];
	}

	/**
	 * Parts of the uploaded resource pack that won't be in the exported one
	 */
	public omittedResources() {
		return this.resourceWrapperDTO?.omittedResources ?? [];
	}

	public getStatus() {
		return this.status;
	}

	public hasData() {
		return !!this.resourceWrapperDTO;
	}

	public isMinecraftPaused() {
		return this.resourceWrapperDTO?.isMinecraftPaused ?? true;
	}

	public getExportDirectory() {
		return this.resourceWrapperDTO?.exportDirectory ?? "";
	}

	/**
	 * Lets the game do something that doesn't change the resource pack, so nothing on this page is replaced
	 */
	public sendCommand(endpoint: string) {
		this.sendRequest(this.httpClient.get<ResourceWrapperDTO | null>(DataService.getUrl(endpoint)), true);
	}

	private sendGetRequest(endpoint: string) {
		this.sendRequest(this.httpClient.get<ResourceWrapperDTO | null>(DataService.getUrl(endpoint)), false);
	}

	/**
	 * @param errorCallback called if the game rejects the request. Without it, or if the game can't be reached, the page shows that the connection failed.
	 */
	public sendPostRequest(endpoint: string, body: any, contentType?: string, callback?: () => void, errorCallback?: () => void) {
		this.sendRequest(this.httpClient.post<ResourceWrapperDTO | null>(DataService.getUrl(endpoint), body, contentType ? {headers: {"content-type": contentType}} : undefined), false, callback, errorCallback);
	}

	/**
	 * @param request its answer is empty if no resource pack is open in the game (for example after the game was restarted)
	 */
	private sendRequest(request: Observable<ResourceWrapperDTO | null>, isCommand: boolean, callback?: () => void, errorCallback?: () => void) {
		const packNumber = this.packNumber;
		request.pipe(catchError((error: HttpErrorResponse) => {
			if (!errorCallback || error.status === 0) {
				this.status = "error";
			}
			if (errorCallback) {
				errorCallback();
			}
			return EMPTY;
		})).subscribe(data => {
			this.status = "ok";
			if (packNumber === this.packNumber) {
				if (!data) {
					this.resourceWrapperDTO = undefined;
				} else if (!this.resourceWrapperDTO) {
					this.resourceWrapperDTO = data;
				} else if (isCommand) {
					this.resourceWrapperDTO.isMinecraftPaused = data.isMinecraftPaused;
				} else {
					// The vehicles on this page are newer than those in the answer, and open dialogs still write to them
					this.resourceWrapperDTO = {...data, vehicles: this.resourceWrapperDTO.vehicles};
				}
			}
			if (callback) {
				callback();
			}
		});
	}

	public static getUrl(endpoint: string) {
		const pathName = document.location.pathname;
		return `${document.location.origin}${pathName.substring(0, pathName.length - 8)}mtr/api/creator/${endpoint}`;
	}
}
